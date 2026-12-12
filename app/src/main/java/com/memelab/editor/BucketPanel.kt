package com.memelab.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

/*
 * Bucket tool UI in two steps (ibisPaint X style):
 *   1. BucketQuickPanel  - small floating card above the bottom toolbar: 4 mode icons, Gap Recognition switch, gear.
 *   2. BucketSettingsPanel - the gear opens the full settings panel (check button closes it back to the quick card).
 * Everything reads/writes the canvas through [BucketAccess]; no fill state lives in Compose.
 */

/** Bridge to the canvas' fill settings, implemented by MainActivity. */
interface BucketAccess {
    /** 0 = Fill, 1 = Erase (bucket eraser), 2 = Surrounding Fill, 3 = Surrounding Eraser. */
    var mode: Int
    var boundary: String            // "Opacity" | "Color"
    var strengthPct: Int            // 0..100 (fill tolerance)
    var unpainted: Boolean
    var expansionPx: Int            // -8..8
    var gapPx: Int                  // 0 = off, 1..4 = on
    var continuous: Boolean
    var underLine: Boolean
    var matchingColors: Boolean
    var referUpper: Boolean
    var reference: String           // "Current Layer" | "Specific Layer" | "Canvas"
    fun activeLayerIsReference(): Boolean
    fun toggleActiveLayerReference()
    fun autoLayerSetup()
    fun autoFillFromHints()
    fun resetToRecommended()
}

private val BCardOuter = Color(0xFF626262)
private val BCardInner = Color(0xFF474747)
private val BTrackOff = Color(0xFFB4B4B4)
private val BBlue = Color(0xFF3F6FB5)
private val BText = Color.White
private val BMuted = Color(0xFFD2D2D2)
private val BSliderBlue = Color(0xFF4D78B8)

// ──────────────────────────────────────────────── entry point (two-step state) ───────────────────────────────────────────────

@Composable
internal fun BucketPanel(s: EditorUiState, vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    val access = cb.bucketAccess ?: return
    var expanded by remember { mutableStateOf(false) }
    // The empty pointerInput stops taps on blank panel areas from reaching the dismiss scrim underneath.
    val block = Modifier.pointerInput(Unit) {}
    if (!expanded) {
        BucketQuickPanel(access, modifier.fillMaxWidth(0.84f).then(block)) { expanded = true }
    } else {
        BucketSettingsPanel(s, access, cb, modifier.padding(end = 4.dp).fillMaxWidth(0.81f).then(block)) { expanded = false }
    }
}

// ───────────────────────────────────────────────────── step 1: quick panel ─────────────────────────────────────────────────────

@Composable
private fun BucketQuickPanel(access: BucketAccess, modifier: Modifier, onGear: () -> Unit) {
    var mode by remember { mutableIntStateOf(access.mode) }
    var gapOn by remember { mutableStateOf(access.gapPx > 0) }

    Row(
        modifier.clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 0.dp, bottomEnd = 0.dp)).background(BCardOuter).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(BCardInner).padding(8.dp)) {
            ModeButtons(mode) { mode = it; access.mode = it }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Gap Recognition", Modifier.weight(1f), color = BText, fontSize = 19.sp)
                BucketSwitch(gapOn) { gapOn = it; access.gapPx = if (it) 1 else 0 }
            }
        }
        Box(
            Modifier.padding(start = 6.dp).size(52.dp).clip(CircleShape).clickable(onClick = onGear)
                .semantics { contentDescription = "Bucket settings" },
            contentAlignment = Alignment.Center
        ) { BucketGlyph("gear", BText, Modifier.size(34.dp)) }
    }
}

/** Four icon mode buttons in one rounded strip; the active mode is a white segment. */
@Composable
private fun ModeButtons(selected: Int, onPick: (Int) -> Unit) {
    val glyphs = listOf("fill", "erase", "surround_fill", "surround_erase")
    val names = listOf("Fill", "Eraser bucket", "Surrounding fill", "Surrounding eraser")
    Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, Color.White, RoundedCornerShape(9.dp))) {
        glyphs.forEachIndexed { i, g ->
            val on = selected == i
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (on) Color.White else Color.Transparent)
                    .clickable { onPick(i) }.semantics { contentDescription = names[i] },
                contentAlignment = Alignment.Center
            ) { BucketGlyph(g, if (on) Color.Black else Color.White, Modifier.size(34.dp)) }
            if (i < glyphs.lastIndex) Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White))
        }
    }
}

// ─────────────────────────────────────────────────── step 2: settings panel ───────────────────────────────────────────────────

@Composable
private fun BucketSettingsPanel(s: EditorUiState, access: BucketAccess, cb: EditorShellCallbacks, modifier: Modifier, onDone: () -> Unit) {
    var boundary by remember { mutableStateOf(access.boundary) }
    var strength by remember { mutableFloatStateOf(access.strengthPct.toFloat()) }
    var unpainted by remember { mutableStateOf(access.unpainted) }
    var expansion by remember { mutableFloatStateOf(access.expansionPx.toFloat()) }
    var gapOn by remember { mutableStateOf(access.gapPx > 0) }
    var continuous by remember { mutableStateOf(access.continuous) }
    var underLine by remember { mutableStateOf(access.underLine) }
    var matching by remember { mutableStateOf(access.matchingColors) }
    var upper by remember { mutableStateOf(access.referUpper) }
    var reference by remember { mutableStateOf(access.reference) }
    var isRef by remember { mutableStateOf(access.activeLayerIsReference()) }

    fun reload() {
        boundary = access.boundary; strength = access.strengthPct.toFloat(); unpainted = access.unpainted
        expansion = access.expansionPx.toFloat(); gapOn = access.gapPx > 0; continuous = access.continuous
        underLine = access.underLine; matching = access.matchingColors; upper = access.referUpper
        reference = access.reference; isRef = access.activeLayerIsReference()
    }

    val screenH = LocalConfiguration.current.screenHeightDp
    val maxH = (screenH - 160f).coerceAtLeast(320f).dp

    Column(
        modifier.heightIn(max = maxH).clip(RoundedCornerShape(18.dp)).background(BCardOuter)
            .verticalScroll(rememberScrollState()).padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Bucket", Modifier.weight(1f).padding(start = 2.dp), color = BText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onDone).semantics { contentDescription = "Done" },
                contentAlignment = Alignment.Center
            ) { BucketGlyph("check", BText, Modifier.size(24.dp)) }
        }

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BCardInner).padding(horizontal = 9.dp, vertical = 8.dp)) {
            Text("Boundary", color = BText, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("Opacity", "Color"), boundary) { boundary = it; access.boundary = it }
            Spacer(Modifier.height(8.dp))

            SliderBlock("Strength", "${strength.toInt()}%", strength, 0f..100f, null, true, 1f) { strength = it; access.strengthPct = it.toInt() }
            SwitchRow("Unpainted Recognition", unpainted) { unpainted = it; access.unpainted = it }
            SliderBlock("Expansion", "${expansion.toInt()}", expansion, -8f..8f, BSliderBlue, false, 1f) { expansion = it; access.expansionPx = it.toInt() }
            SwitchRow("Gap Recognition", gapOn) { gapOn = it; access.gapPx = if (it) 1 else 0 }
            SwitchRow("Continuous Filling", continuous) { continuous = it; access.continuous = it }
            SwitchRow("Under Line", underLine) { underLine = it; access.underLine = it }
            SwitchRow("Fill Matching Colors", matching) { matching = it; access.matchingColors = it }
            SwitchRow("Refer to Upper Layer", upper) { upper = it; access.referUpper = it }
        }

        Text("Reference Layer", Modifier.padding(start = 2.dp, top = 2.dp), color = BText, fontSize = 16.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(BCardInner).padding(8.dp)) {
            Segmented(listOf("Current Layer", "Specific Layer", "Canvas"), reference, small = true) { reference = it; access.reference = it }
            Spacer(Modifier.height(8.dp))
            LayerPreviewBox(s, cb, dimmed = reference != "Specific Layer", isReference = isRef) {
                access.toggleActiveLayerReference(); isRef = access.activeLayerIsReference()
            }
        }

        SmallDarkButton("1. Auto Layer Setup", Modifier.fillMaxWidth()) { access.autoLayerSetup() }
        SmallDarkButton("2. Fill from Hints", Modifier.fillMaxWidth()) { access.autoFillFromHints() }
        Box(
            Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black)
                .clickable { access.resetToRecommended(); reload() },
            contentAlignment = Alignment.Center
        ) { Text("Reset", color = Color.White, fontSize = 16.sp) }
    }
}

@Composable
private fun SliderBlock(
    title: String, readout: String, value: Float, range: ClosedFloatingPointRange<Float>,
    fill: Color?, checker: Boolean, step: Float, onChange: (Float) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = BText, fontSize = 16.sp)
        Text(readout, Modifier.padding(end = 46.dp), color = BMuted, fontSize = 14.sp, textAlign = TextAlign.End)
    }
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(plus = false) { onChange((value - step).coerceIn(range.start, range.endInclusive)) }
        IbisSlider(value.coerceIn(range.start, range.endInclusive), range, onChange, fill, checker, Modifier.weight(1f).padding(horizontal = 4.dp))
        StepButton(plus = true) { onChange((value + step).coerceIn(range.start, range.endInclusive)) }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = BText, fontSize = 16.sp)
        BucketSwitch(checked, onChange)
    }
}

/** Pill switch: grey track + white knob when off, blue track when on. */
@Composable
private fun BucketSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.width(50.dp).height(28.dp).clip(RoundedCornerShape(14.dp))
            .background(if (checked) BBlue else BTrackOff)
            .clickable { onChange(!checked) }.padding(2.dp)
    ) {
        Box(Modifier.align(if (checked) Alignment.CenterEnd else Alignment.CenterStart).size(24.dp).clip(CircleShape).background(Color.White))
    }
}

/** White-selected segmented control with a thin white outline (Opacity | Color, Current Layer | ...). */
@Composable
private fun Segmented(options: List<String>, selected: String, small: Boolean = false, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(7.dp)).border(1.dp, Color.White, RoundedCornerShape(7.dp))) {
        options.forEachIndexed { i, name ->
            val on = name == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (on) Color.White else Color.Transparent).clickable { onPick(name) },
                contentAlignment = Alignment.Center
            ) { Text(name, color = if (on) Color.Black else Color.White, fontSize = if (small) 14.sp else 16.sp, maxLines = 1) }
            if (i < options.lastIndex && !on && options[i + 1] != selected) Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White))
        }
    }
}

@Composable
private fun SmallDarkButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(BCardInner).border(1.dp, Color(0xFF7A7A7A), RoundedCornerShape(18.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontSize = 14.sp, maxLines = 1) }
}

/** Reference layer card: checker thumbnail of the active layer, number, visibility dot, opacity and blend mode. */
@Composable
private fun LayerPreviewBox(s: EditorUiState, cb: EditorShellCallbacks, dimmed: Boolean, isReference: Boolean, onToggleReference: () -> Unit) {
    val layer = s.layers.firstOrNull { it.id == s.activeLayerId }
    val number = (s.layers.indexOfFirst { it.id == s.activeLayerId } + 1).coerceAtLeast(1)
    val thumb = remember(s.activeLayerId, s.thumbnailRevision) { layer?.let { cb.layerThumbnail(it.id) } }
    Row(
        Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF9A9A9A))
            .border(1.dp, Color(0xFFD0D0D0), RoundedCornerShape(8.dp)).alpha(if (dimmed) 0.55f else 1f)
            .clickable(onClick = onToggleReference).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(6.dp)).border(2.dp, Color(0xFF3A3A3A), RoundedCornerShape(6.dp))) {
            Canvas(Modifier.matchParentSize()) {
                val cell = 8.dp.toPx(); var row = 0; var y = 0f
                while (y < size.height) {
                    var col = 0; var x = 0f
                    while (x < size.width) { drawRect(if ((row + col) % 2 == 0) Color.White else Color(0xFFCFCFCF), Offset(x, y), Size(cell, cell)); x += cell; col++ }
                    y += cell; row++
                }
            }
            thumb?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = Modifier.matchParentSize()) }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("$number", color = Color(0xFF333333), fontSize = 15.sp)
            Text(layer?.name ?: "", color = Color(0xFF333333), fontSize = 13.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${((layer?.opacity ?: 1f) * 100).toInt()}%", color = Color(0xFF333333), fontSize = 16.sp)
            Text(layer?.blendMode ?: "Normal", color = Color(0xFF333333), fontSize = 14.sp)
            Text(if (isReference) "Reference ✓" else "Tap: set as reference", color = Color(0xFF333333), fontSize = 11.sp)
        }
    }
}

// ───────────────────────────────────────────────────────── glyphs ───────────────────────────────────────────────────────────────

/** Canvas-drawn icons (no icon-library dependency). Strokes are thin, ibis-style. */
@Composable
private fun BucketGlyph(name: String, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = (w * 0.07f).coerceAtLeast(1.6f)
        fun p(x: Float, y: Float) = Offset(w * x, h * y)
        val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * .09f, w * .07f), 0f)
        when (name) {
            "fill" -> drawBucket(tint, w, h)
            "erase" -> {
                // Eraser block, tilted
                val path = Path().apply {
                    moveTo(w * .22f, h * .62f); lineTo(w * .55f, h * .20f); lineTo(w * .88f, h * .45f)
                    lineTo(w * .55f, h * .88f); lineTo(w * .40f, h * .88f); close()
                }
                drawPath(path, tint, style = Fill)
                drawLine(Color(0x66000000), p(.40f, .88f), p(.88f, .45f), sw * .8f)
            }
            "surround_fill" -> {
                drawCircle(tint, w * .36f, p(.5f, .5f), style = Stroke(sw, pathEffect = dash))
                drawCircle(tint, w * .22f, p(.5f, .5f), style = Fill)
            }
            "surround_erase" -> {
                drawCircle(tint, w * .36f, p(.5f, .5f), style = Stroke(sw, pathEffect = dash))
                val cell = w * .13f
                var row = 0; var y = h * .22f
                while (y < h * .78f) {
                    var col = 0; var x = w * .22f
                    while (x < w * .78f) {
                        val cx = x + cell / 2 - w * .5f; val cy = y + cell / 2 - h * .5f
                        if (cx * cx + cy * cy < (w * .26f) * (w * .26f) && (row + col) % 2 == 0) drawRect(tint, Offset(x, y), Size(cell, cell))
                        x += cell; col++
                    }
                    y += cell; row++
                }
            }
            "check" -> drawPath(
                Path().apply { moveTo(w * .14f, h * .54f); lineTo(w * .40f, h * .78f); lineTo(w * .88f, h * .22f) },
                tint, style = Stroke(sw * 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            "gear" -> {
                val teeth = 8
                val outer = w * .46f; val inner = w * .35f
                val path = Path()
                for (i in 0 until teeth * 2) {
                    val a0 = (i * Math.PI / teeth - Math.PI / (teeth * 2)).toFloat()
                    val a1 = a0 + (Math.PI / teeth).toFloat()
                    val r = if (i % 2 == 0) outer else inner
                    val x0 = w * .5f + kotlin.math.cos(a0) * r; val y0 = h * .5f + kotlin.math.sin(a0) * r
                    val x1 = w * .5f + kotlin.math.cos(a1) * r; val y1 = h * .5f + kotlin.math.sin(a1) * r
                    if (i == 0) path.moveTo(x0, y0) else path.lineTo(x0, y0)
                    path.lineTo(x1, y1)
                }
                path.close()
                drawPath(path, tint, style = Fill)
                drawCircle(BCardOuter, w * .16f, p(.5f, .5f))
            }
            else -> Unit
        }
    }
}

private fun DrawScope.drawBucket(tint: Color, w: Float, h: Float) {
    // Tilted paint bucket with a drip, like the Bucket icon in the toolbar.
    val body = Path().apply {
        moveTo(w * .50f, h * .12f); lineTo(w * .88f, h * .50f); lineTo(w * .52f, h * .86f); lineTo(w * .14f, h * .48f); close()
    }
    drawPath(body, tint, style = Fill)
    drawLine(Color(0x55000000), Offset(w * .22f, h * .46f), Offset(w * .60f, h * .24f), 1.5f)
    drawCircle(tint, w * .06f, Offset(w * .90f, h * .72f))
}
