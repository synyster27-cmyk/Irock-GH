package com.memelab.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

/*
 * ibis Paint X style color window.
 *
 * Layout (top to bottom), measured from an ibis Paint X screenshot:
 *   header      "Color"  .......................  [previous | current]
 *   wheel       thick hue ring + S/V diamond, hex code in the bottom-left corner
 *   sliders     value  (-)  ======o======  (+)      x3  (R G B  or  H S B)
 *   opacity     89%    (-)  ======o======  (+)
 *   tab bar     Palette | RGB | HSB   (black bar, active tab is blue)
 *
 * Compact on purpose: the panel is capped at 320dp wide, the wheel at 224dp, and everything fits
 * without scrolling. Palette colors live in their own tab instead of stretching the panel.
 */

private enum class ColorTab(val label: String) { PALETTE("Palette"), RGB("RGB"), HSB("HSB") }

/** Remembers the tab between openings of the panel (ibis does the same). */
private var lastColorTab = ColorTab.RGB

private val PanelColor = Color(0xF2646464)
private val PanelBorder = Color(0x667A7A7A)
private val WheelWell = Color(0xFF545454)
private val TabActive = Color(0xFF75B8FF)
private val WheelMaxSize = 224.dp
private val PanelMaxWidth = 320.dp

/** Keeps hue/saturation/brightness stable while editing, so dragging S or B to 0 does not reset H. */
private class ColorHsvMemory {
    // Snapshot state, so sliders redraw even when a change leaves the RGB value unchanged (e.g. hue at 0% saturation).
    var h by mutableFloatStateOf(0f)
    var s by mutableFloatStateOf(0f)
    var v by mutableFloatStateOf(0f)
    private val tmp = FloatArray(3)

    fun sync(argb: Int) {
        val mine = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)) and 0xFFFFFF
        if (mine == (argb and 0xFFFFFF)) return
        android.graphics.Color.colorToHSV(argb, tmp)
        if (tmp[1] > 0f && tmp[2] > 0f) h = tmp[0]
        if (tmp[2] > 0f) s = tmp[1]
        v = tmp[2]
    }

    fun toArgb(alpha: Int): Int = android.graphics.Color.HSVToColor(alpha, floatArrayOf(h, s, v))
    fun color(h: Float, s: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
}

@Composable
internal fun IbisColorWindow(
    s: EditorUiState,
    vm: EditorViewModel,
    cb: EditorShellCallbacks,
    modifier: Modifier = Modifier
) {
    val active = s.activeColor
    val argb = active.toArgb()
    val alphaInt = (active.alpha * 255f).roundToInt()
    // "Previous" = the color the panel was opened with, so it stays put while you drag.
    val beforeEdit = remember { active }
    var tab by remember { mutableStateOf(lastColorTab) }
    val hsv = remember { ColorHsvMemory() }
    hsv.sync(argb)

    val push: (Color) -> Unit = { c -> vm.setColor(c); cb.setColor(c) }
    val pushNow by rememberUpdatedState(push)

    val r = (active.red * 255f).roundToInt()
    val g = (active.green * 255f).roundToInt()
    val b = (active.blue * 255f).roundToInt()
    fun setRgb(nr: Int, ng: Int, nb: Int) = push(Color(nr.coerceIn(0, 255), ng.coerceIn(0, 255), nb.coerceIn(0, 255), alphaInt))
    fun setHsv(nh: Float, ns: Float, nv: Float) {
        hsv.h = nh.coerceIn(0f, 360f); hsv.s = ns.coerceIn(0f, 1f); hsv.v = nv.coerceIn(0f, 1f)
        push(Color(hsv.toArgb(alphaInt)))
    }

    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .widthIn(max = PanelMaxWidth)
            .fillMaxWidth()
            .clip(shape)
            .background(PanelColor)
            .border(1.dp, PanelBorder, shape)
            .pointerInput(Unit) {} // keep touches from reaching the "tap outside to close" layer
            .padding(8.dp)
    ) {
        // ── Header ────────────────────────────────────────────────────────────────
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Color", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
            Row(Modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
                Box(Modifier.size(34.dp, 26.dp).background(beforeEdit).clickable { push(beforeEdit) })
                Box(Modifier.size(34.dp, 26.dp).background(active))
            }
        }
        Spacer(Modifier.height(6.dp))

        // ── Wheel ─────────────────────────────────────────────────────────────────
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(WheelWell).padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx -> ColorWheelView(ctx, argb) { picked -> pushNow(Color(picked)) } },
                update = { view -> if (view.selectedColor != argb) view.setColor(argb) },
                modifier = Modifier.sizeIn(maxWidth = WheelMaxSize, maxHeight = WheelMaxSize).fillMaxWidth().aspectRatio(1f)
            )
            Text(
                String.format(java.util.Locale.US, "#%06X", argb and 0xFFFFFF),
                color = Color.White, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 2.dp)
            )
        }
        Spacer(Modifier.height(4.dp))

        // ── Channel area (fixed height so the panel does not jump between tabs) ─────
        Box(Modifier.fillMaxWidth().height(102.dp)) {
            when (tab) {
                ColorTab.RGB -> Column {
                    ColorChannelRow(r.toString(), r / 255f, { setRgb(r + it, g, b) },
                        { size -> gradientTrack(size, listOf(Color(0, g, b), Color(255, g, b))) }) { setRgb((it * 255f).roundToInt(), g, b) }
                    ColorChannelRow(g.toString(), g / 255f, { setRgb(r, g + it, b) },
                        { size -> gradientTrack(size, listOf(Color(r, 0, b), Color(r, 255, b))) }) { setRgb(r, (it * 255f).roundToInt(), b) }
                    ColorChannelRow(b.toString(), b / 255f, { setRgb(r, g, b + it) },
                        { size -> gradientTrack(size, listOf(Color(r, g, 0), Color(r, g, 255))) }) { setRgb(r, g, (it * 255f).roundToInt()) }
                }
                ColorTab.HSB -> Column {
                    val rainbow = remember { (0..6).map { hsv.color(it * 60f, 1f, 1f) } }
                    ColorChannelRow(hsv.h.roundToInt().toString(), hsv.h / 360f, { setHsv(hsv.h + it, hsv.s, hsv.v) },
                        { size -> gradientTrack(size, rainbow) }) { setHsv(it * 360f, hsv.s, hsv.v) }
                    ColorChannelRow((hsv.s * 100f).roundToInt().toString(), hsv.s, { setHsv(hsv.h, hsv.s + it / 100f, hsv.v) },
                        { size -> gradientTrack(size, listOf(hsv.color(hsv.h, 0f, hsv.v), hsv.color(hsv.h, 1f, hsv.v))) }) { setHsv(hsv.h, it, hsv.v) }
                    ColorChannelRow((hsv.v * 100f).roundToInt().toString(), hsv.v, { setHsv(hsv.h, hsv.s, hsv.v + it / 100f) },
                        { size -> gradientTrack(size, listOf(Color.Black, hsv.color(hsv.h, hsv.s, 1f))) }) { setHsv(hsv.h, hsv.s, it) }
                }
                ColorTab.PALETTE -> ColorPaletteArea(s, onPick = { push(it) }, onSave = { vm.savePaletteColor() }, onEyedropper = cb.eyedropper)
            }
        }

        // ── Divider + opacity ─────────────────────────────────────────────────────
        Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Color(0x33000000)))
        val alphaPercent = (active.alpha * 100f).roundToInt()
        ColorChannelRow("$alphaPercent%", active.alpha, { push(active.copy(alpha = ((alphaInt + it) / 255f).coerceIn(0f, 1f))) },
            { size -> checkerTrack(size, listOf(active.copy(alpha = 0f), active.copy(alpha = 1f))) }) { push(active.copy(alpha = it)) }
        Spacer(Modifier.height(6.dp))

        // ── Tab bar ───────────────────────────────────────────────────────────────
        Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black)) {
            ColorTab.values().forEach { t ->
                val selected = t == tab
                val tint = if (selected) TabActive else Color.White
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable { tab = t; lastColorTab = t },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Canvas(Modifier.size(22.dp)) { drawTabIcon(t, tint) }
                    Text(t.label, color = tint, fontSize = 11.sp)
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────
// Rows and controls
// ─────────────────────────────────────────────────────────────────────────────────────

/** value text, (-), slider, (+). [onStep] receives -1 or +1. */
@Composable
private fun ColorChannelRow(
    valueText: String,
    fraction: Float,
    onStep: (Int) -> Unit,
    drawTrack: DrawScope.(Size) -> Unit,
    onFraction: (Float) -> Unit
) {
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(valueText, color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(38.dp))
        ColorStepButton(plus = false) { onStep(-1) }
        ColorChannelSlider(fraction, drawTrack, onFraction, Modifier.weight(1f))
        ColorStepButton(plus = true) { onStep(1) }
    }
}

@Composable
private fun ColorStepButton(plus: Boolean, onClick: () -> Unit) {
    Canvas(Modifier.size(28.dp).clip(CircleShape).background(Color.Black).clickable(onClick = onClick)) {
        val c = center
        val len = size.minDimension * 0.26f
        val sw = 2.dp.toPx()
        drawLine(Color.White, Offset(c.x - len, c.y), Offset(c.x + len, c.y), sw, StrokeCap.Round)
        if (plus) drawLine(Color.White, Offset(c.x, c.y - len), Offset(c.x, c.y + len), sw, StrokeCap.Round)
    }
}

/** Thin gradient track with a big white round thumb, like ibis Paint X. */
@Composable
private fun ColorChannelSlider(
    fraction: Float,
    drawTrack: DrawScope.(Size) -> Unit,
    onFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latest by rememberUpdatedState(onFraction)
    Canvas(
        modifier.height(32.dp)
            .pointerInput(Unit) {
                val pad = 12.dp.toPx()
                detectTapGestures { latest(((it.x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                val pad = 12.dp.toPx()
                detectDragGestures { change, _ ->
                    change.consume()
                    latest(((change.position.x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f))
                }
            }
    ) {
        val pad = 12.dp.toPx()
        val trackH = 10.dp.toPx()
        val trackSize = Size(size.width - 2 * pad, trackH)
        translate(left = pad, top = (size.height - trackH) / 2f) { drawTrack(trackSize) }
        val cx = pad + trackSize.width * fraction.coerceIn(0f, 1f)
        drawCircle(Color(0x55000000), radius = 12.5.dp.toPx(), center = Offset(cx, size.height / 2f))
        drawCircle(Color.White, radius = 11.dp.toPx(), center = Offset(cx, size.height / 2f))
    }
}

private fun DrawScope.gradientTrack(size: Size, colors: List<Color>) {
    drawRoundRect(Brush.horizontalGradient(colors), Offset.Zero, size, CornerRadius(size.height / 2f))
}

/** Checkerboard under a gradient, so transparency is visible on the opacity slider. */
private fun DrawScope.checkerTrack(size: Size, colors: List<Color>) {
    val path = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2f))) }
    clipPath(path) {
        val cell = size.height / 2f
        var col = 0
        var x = 0f
        while (x < size.width) {
            for (row in 0..1) {
                drawRect(if ((col + row) % 2 == 0) Color.White else Color(0xFF9A9A9A), Offset(x, row * cell), Size(cell, cell))
            }
            x += cell; col++
        }
        drawRect(Brush.horizontalGradient(colors), Offset.Zero, size)
    }
}

@Composable
private fun ColorPaletteArea(s: EditorUiState, onPick: (Color) -> Unit, onSave: () -> Unit, onEyedropper: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            s.paletteColors.chunked(8).forEach { row ->
                Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { swatch ->
                        val selected = swatch == s.activeColor
                        Box(
                            Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(swatch)
                                .border(if (selected) 2.dp else 1.dp, if (selected) TabActive else Color(0x99FFFFFF), RoundedCornerShape(7.dp))
                                .clickable { onPick(swatch) }
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(32.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ColorPillButton("＋ Save color", Modifier.weight(1f), onSave)
            ColorPillButton("Pick from canvas", Modifier.weight(1f), onEyedropper)
        }
    }
}

@Composable
private fun ColorPillButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Color.Black).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = 12.sp, maxLines = 1)
    }
}

private fun DrawScope.drawTabIcon(tab: ColorTab, tint: Color) {
    val w = size.minDimension
    when (tab) {
        ColorTab.PALETTE -> {
            val cell = w * 0.26f
            val gap = (w - cell * 3f) / 2f
            for (i in 0..2) for (j in 0..2) {
                drawRoundRect(tint, Offset(i * (cell + gap), j * (cell + gap)), Size(cell, cell), CornerRadius(cell * 0.2f))
            }
        }
        ColorTab.RGB -> {
            val rad = w * 0.30f
            val sw = Stroke(2.dp.toPx())
            drawCircle(tint, rad, Offset(w * 0.50f, w * 0.33f), style = sw)
            drawCircle(tint, rad, Offset(w * 0.34f, w * 0.64f), style = sw)
            drawCircle(tint, rad, Offset(w * 0.66f, w * 0.64f), style = sw)
        }
        ColorTab.HSB -> {
            drawCircle(tint, w * 0.38f, center, style = Stroke(w * 0.2f))
        }
    }
}
