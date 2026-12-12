package com.memelab.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.memelab.editor.tools.SmudgeTexture
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * ibisPaint-style Brush selector (master/detail):
 *   1. live stroke preview card (checkerboard) + lock action + active brush name
 *   2. Basic / Custom / Online tabs + search
 *   3. left category rail (filters) | right scrollable brush list (sample, name, size, "+" and ">")
 *   4. Thickness / Opacity pinned at the bottom (slider, "-", "+", numeric readout)
 *
 * All state is read from / written to the canvas through EditorShellCallbacks, exactly like the old stacked panel.
 */

private val PanelGray = Color(0xFF666666)
private val TabTrack = Color(0xFF7D7D7D)
private val RailActive = Color(0xFF4C8DF6)
private val RowSelected = Color(0xFFD6E4FA)
private val RowDivider = Color(0xFFE4E4E4)
private val ControlsBg = Color(0xDD444444)
private val InkText = Color(0xFF111111)
private val MutedText = Color(0xFF5A5A5A)
private val SliderBlue = Color(0xFF4D78B8)

/** "Keep thickness/opacity when switching brushes" — the lock icon on the preview card. Survives panel re-opens. */
private var brushPanelKeepValues by mutableStateOf(false)

internal object BrushCatalog {
    val styles: List<BrushStyle> = BrushStyle.values().toList()

    private val labels: Map<BrushStyle, String> = mapOf(
        BrushStyle.PRO_PEN to "Pro Pen", BrushStyle.PEN to "Pen", BrushStyle.MARKER to "Marker",
        BrushStyle.AIRBRUSH to "Airbrush", BrushStyle.PENCIL to "Pencil", BrushStyle.SOFT_PENCIL to "Soft Pencil (6B)", BrushStyle.COLORED_PENCIL to "Colored Pencil", BrushStyle.CHARCOAL to "Charcoal", BrushStyle.NEON to "Neon",
        BrushStyle.CHALK to "Chalk", BrushStyle.CALLIGRAPHY to "Calligraphy", BrushStyle.SOFT to "Soft Brush",
        BrushStyle.GRAIN to "Grain", BrushStyle.DOTS to "Dots", BrushStyle.PARTICLES to "Particles",
        BrushStyle.TRIANGLE_STAMP to "Triangle Stamp", BrushStyle.ROUGH to "Rough", BrushStyle.DIP_PEN to "Dip Pen (Hard)",
        BrushStyle.G_PEN to "G-Pen", BrushStyle.MAPPING_PEN to "Mapping Pen", BrushStyle.SOFT_MAPPING_PEN_BLEED to "Soft Mapping Pen (Bleed)", BrushStyle.TECHNICAL_PEN to "Technical Pen",
        BrushStyle.FELT_TIP to "Felt Tip Pen (Hard)", BrushStyle.BRUSH_PEN to "Brush Pen", BrushStyle.REALISTIC_INK to "Realistic Ink",
        BrushStyle.MONOLINE to "Monoline", BrushStyle.WATERCOLOR to "Watercolor", BrushStyle.OIL_PAINT to "Oil Paint", BrushStyle.ACRYLIC to "Acrylic", BrushStyle.GOUACHE to "Gouache",
        BrushStyle.FLAT_BRUSH to "Flat Brush", BrushStyle.DRY_BRUSH to "Dry Brush", BrushStyle.SPLATTER to "Splatter",
        BrushStyle.PIXEL_BRUSH to "Pixel Brush", BrushStyle.SLICED_LINE to "Sliced Line",
        BrushStyle.SKETCH_PENCIL to "Sketch Pencil", BrushStyle.COARSE_PENCIL to "Coarse Pencil"
    )

    fun label(style: BrushStyle): String =
        labels[style] ?: style.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }

    val categories = listOf("All", "Simple", "Sketch", "Comic", "Ink", "Vector", "Airbrush", "Watercolor")

    private val simple = setOf(BrushStyle.PEN, BrushStyle.PRO_PEN, BrushStyle.MONOLINE, BrushStyle.DIP_PEN, BrushStyle.G_PEN)
    private val sketch = setOf(BrushStyle.PENCIL, BrushStyle.SOFT_PENCIL, BrushStyle.COLORED_PENCIL, BrushStyle.CHARCOAL, BrushStyle.CHALK, BrushStyle.GRAIN, BrushStyle.ROUGH, BrushStyle.DRY_BRUSH, BrushStyle.SLICED_LINE, BrushStyle.SKETCH_PENCIL, BrushStyle.COARSE_PENCIL)
    private val comic = setOf(BrushStyle.DIP_PEN, BrushStyle.G_PEN, BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED, BrushStyle.TECHNICAL_PEN, BrushStyle.FELT_TIP, BrushStyle.BRUSH_PEN)
    private val ink = setOf(
        BrushStyle.PRO_PEN, BrushStyle.PEN, BrushStyle.DIP_PEN, BrushStyle.G_PEN, BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED,
        BrushStyle.TECHNICAL_PEN, BrushStyle.FELT_TIP, BrushStyle.MONOLINE, BrushStyle.REALISTIC_INK, BrushStyle.BRUSH_PEN
    )
    private val vector = setOf(BrushStyle.MONOLINE, BrushStyle.TECHNICAL_PEN, BrushStyle.PIXEL_BRUSH)
    private val airbrush = setOf(BrushStyle.AIRBRUSH, BrushStyle.SOFT)
    private val watercolor = setOf(BrushStyle.WATERCOLOR, BrushStyle.OIL_PAINT, BrushStyle.ACRYLIC, BrushStyle.GOUACHE, BrushStyle.FLAT_BRUSH, BrushStyle.DRY_BRUSH)

    fun inCategory(style: BrushStyle, category: String): Boolean = when (category) {
        "All" -> true
        "Simple" -> style in simple
        "Sketch" -> style in sketch
        "Comic" -> style in comic
        "Ink" -> style in ink
        "Vector" -> style in vector
        "Airbrush" -> style in airbrush
        "Watercolor" -> style in watercolor
        else -> false
    }

    fun glyphFor(category: String): String = when (category) {
        "All" -> "all"; "Simple" -> "simple"; "Sketch" -> "sketch"; "Comic" -> "comic"
        "Ink" -> "ink"; "Vector" -> "vector"; "Airbrush" -> "airbrush"; else -> "watercolor"
    }

    /** Pens whose sample stroke tapers at both ends, like the Dip Pen sample in ibisPaint. */
    val tapered = setOf(
        BrushStyle.PRO_PEN, BrushStyle.PEN, BrushStyle.DIP_PEN, BrushStyle.G_PEN,
        BrushStyle.REALISTIC_INK, BrushStyle.BRUSH_PEN, BrushStyle.SLICED_LINE, BrushStyle.SKETCH_PENCIL, BrushStyle.COARSE_PENCIL
    )
}

private fun formatSize(v: Float): String = String.format(java.util.Locale.US, "%.1f", v)

// ───────────────────────────────────────────────────────── panel ─────────────────────────────────────────────────────────

@Composable
internal fun BrushSelectorPanel(activeColor: Color, vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    var tick by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf("Basic") }
    var category by remember { mutableStateOf("All") }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<BrushStyle?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(cb.getBrushFavorites()) }

    val currentName = remember(tick) { cb.getBrushStyleName() }
    val current = remember(currentName) { runCatching { BrushStyle.valueOf(currentName) }.getOrNull() ?: BrushStyle.PEN }
    val maxSize = cb.getToolSizeMax()
    var size by remember(tick) { mutableFloatStateOf(cb.getToolSize() ?: 36f) }
    var opacity by remember(tick) { mutableFloatStateOf((cb.getToolOpacity() ?: 100).toFloat()) }
    // Saved size per preset, read once per brush change (not on every slider frame).
    val presetSizes = remember(tick) { BrushCatalog.styles.associateWith { cb.getBrushPresetSize(it.name) } }

    fun select(style: BrushStyle) {
        val keepSize = size
        val keepOpacity = opacity.toInt()
        cb.setBrushStyle(style.name)
        if (brushPanelKeepValues) { cb.setToolSize(keepSize); cb.setToolOpacity(keepOpacity) }
        tick++
    }

    val visible = remember(tab, category, query, favorites) {
        val q = query.trim().lowercase()
        BrushCatalog.styles.filter { s ->
            BrushCatalog.inCategory(s, category) &&
                (tab != "Custom" || s.name in favorites) &&
                (q.isEmpty() || BrushCatalog.label(s).lowercase().contains(q))
        }
    }

    Column(modifier.clip(RoundedCornerShape(9.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
        // Title row
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Brush (${BrushCatalog.styles.size})", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box {
                Box(Modifier.size(34.dp).clip(CircleShape).clickable { menuOpen = true }, contentAlignment = Alignment.Center) {
                    UiGlyph("more", Color.White, Modifier.size(24.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Save / import / export brushes…") }, onClick = { menuOpen = false; vm.closePopover(); cb.openBrushLibrary() })
                    DropdownMenuItem(text = { Text("Close") }, onClick = { menuOpen = false; vm.closePopover() })
                }
            }
        }

        // 1. Live stroke preview card
        BrushPreviewCard(current, activeColor, size, opacity.toInt(), brushPanelKeepValues) { brushPanelKeepValues = !brushPanelKeepValues }
        Spacer(Modifier.height(8.dp))

        if (detail == null) {
            // 2. Mode tabs + search
            Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(8.dp))
                        .border(2.dp, Color.White, RoundedCornerShape(8.dp)).background(TabTrack).padding(1.dp)
                ) {
                    listOf("Basic", "Custom", "Online").forEach { name ->
                        val on = tab == name
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(7.dp))
                                .background(if (on) Color.White else Color.Transparent).clickable { tab = name },
                            contentAlignment = Alignment.Center
                        ) { Text(name, color = if (on) Color.Black else Color.White, fontSize = 15.sp) }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(Color.Black).clickable {
                        searchOpen = !searchOpen; if (!searchOpen) query = ""
                    },
                    contentAlignment = Alignment.Center
                ) { UiGlyph("search", Color.White, Modifier.size(22.dp)) }
            }
            if (searchOpen) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                Spacer(Modifier.height(6.dp))
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF373737)).focusRequester(focus).padding(horizontal = 12.dp),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text("Search brushes…", color = Color(0xFFBBBBBB), fontSize = 14.sp)
                            inner()
                        }
                    }
                )
            }
            Spacer(Modifier.height(6.dp))

            // 3. Split master-detail body
            Row(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(6.dp))) {
                CategoryRail(category) { category = it }
                Box(Modifier.weight(1f).fillMaxHeight().background(Color.White)) {
                    when {
                        tab == "Online" -> EmptyNote("Online brush downloads are not connected yet.")
                        visible.isEmpty() -> EmptyNote(
                            if (tab == "Custom" && query.isBlank() && category == "All") "Tap + on a brush to add it to Custom." else "No brushes match."
                        )
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(visible, key = { it.name }) { style ->
                                val selected = style == current
                                val shown = if (selected) size else presetSizes[style] ?: size
                                BrushRow(
                                    style = style, selected = selected, sizeLabel = formatSize(shown),
                                    thickness = shown, favorite = style.name in favorites,
                                    onSelect = { select(style) },
                                    onToggleFavorite = { cb.toggleBrushFavorite(style.name); favorites = cb.getBrushFavorites() },
                                    onDetail = { if (!selected) select(style); detail = style }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            BrushDetailPage(Modifier.weight(1f).fillMaxWidth(), current, cb, tick) { detail = null }
        }

        Spacer(Modifier.height(8.dp))

        // 4. Pinned quick-adjust controls
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ControlsBg).padding(horizontal = 12.dp, vertical = 4.dp)) {
            val step = if (size < 10f) 0.1f else 1f
            QuickControl(
                title = "Thickness", readout = "${formatSize(size)}px", value = size.coerceIn(1f, maxSize), range = 1f..maxSize,
                fill = SliderBlue, checker = false, step = step,
                onChange = { size = it; cb.setToolSize(it) }
            )
            QuickControl(
                title = "Opacity", readout = "${opacity.toInt()}%", value = opacity.coerceIn(1f, 100f), range = 1f..100f,
                fill = null, checker = true, step = 1f,
                onChange = { opacity = it.coerceIn(1f, 100f); cb.setToolOpacity(opacity.toInt()) }
            )
        }
    }
}

// ───────────────────────────────────────────────────── preview card ─────────────────────────────────────────────────────

@Composable
private fun BrushPreviewCard(style: BrushStyle, color: Color, size: Float, opacity: Int, locked: Boolean, onToggleLock: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
        Canvas(Modifier.matchParentSize()) { drawBrushChecker(8.dp.toPx()) }
        BrushStrokeSample(style, color, size, opacity, Modifier.matchParentSize().padding(bottom = 14.dp), maxFrac = 0.5f)
        Text(
            BrushCatalog.label(style), Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp),
            color = Color.Black, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(32.dp).clip(RoundedCornerShape(8.dp))
                .background(Color(0x33000000)).clickable(onClick = onToggleLock)
                .semantics { contentDescription = if (locked) "Thickness and opacity locked across brushes" else "Thickness and opacity follow each brush" },
            contentAlignment = Alignment.Center
        ) { UiGlyph(if (locked) "lock" else "unlock", Color(0xFF444444), Modifier.size(22.dp)) }
    }
}

// ──────────────────────────────────────────────────── category rail ─────────────────────────────────────────────────────

@Composable
private fun CategoryRail(selected: String, onPick: (String) -> Unit) {
    Column(Modifier.width(76.dp).fillMaxHeight().background(Color.Black).verticalScroll(rememberScrollState())) {
        BrushCatalog.categories.forEach { cat ->
            val tint = if (cat == selected) RailActive else Color.White
            Column(
                Modifier.fillMaxWidth().height(64.dp).clickable { onPick(cat) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                UiGlyph(BrushCatalog.glyphFor(cat), tint, Modifier.size(26.dp))
                Spacer(Modifier.height(4.dp))
                Text(cat, color = tint, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
    }
}

// ───────────────────────────────────────────────────────── list row ─────────────────────────────────────────────────────────

@Composable
private fun BrushRow(
    style: BrushStyle, selected: Boolean, sizeLabel: String, thickness: Float, favorite: Boolean,
    onSelect: () -> Unit, onToggleFavorite: () -> Unit, onDetail: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(50.dp).background(if (selected) RowSelected else Color.White)
                .clickable(onClick = onSelect).padding(start = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                BrushStrokeSample(style, InkText, thickness, 100, Modifier.fillMaxSize().padding(bottom = 8.dp), maxFrac = 0.34f)
                Text(
                    BrushCatalog.label(style), Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp),
                    color = InkText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(sizeLabel, Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = 6.dp), color = MutedText, fontSize = 12.sp)
            }
            RoundAction(if (favorite) "check" else "plus", if (favorite) RailActive else InkText, if (favorite) "Remove from Custom" else "Add to Custom", onToggleFavorite)
            Spacer(Modifier.width(6.dp))
            RoundAction("chevron_right", InkText, "Brush settings", onDetail)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
    }
}

@Composable
private fun RoundAction(glyph: String, tint: Color, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(Color.White).border(1.dp, Color(0xFFBEBEBE), CircleShape)
            .clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { UiGlyph(glyph, tint, Modifier.size(16.dp)) }
}

@Composable
private fun EmptyNote(text: String) {
    Box(Modifier.fillMaxSize().padding(16.dp)) { Text(text, color = MutedText, fontSize = 14.sp) }
}

// ───────────────────────────────────────────────── detail page ( ">" ) ───────────────────────────────────────────────────────

/** Per-brush settings behind the ">" button: edge blur controls plus the existing advanced parameter panel. */
@Composable
private fun BrushDetailPage(modifier: Modifier, style: BrushStyle, cb: EditorShellCallbacks, tick: Int, onBack: () -> Unit) {
    var showAdvanced by remember { mutableStateOf(false) }
    val blurNow = remember(tick) { cb.getBrushBlur() ?: 0 }
    var blur by remember(tick) { mutableFloatStateOf(blurNow.toFloat()) }
    var shape by remember(tick) { mutableStateOf(cb.getBrushBlurShape()) }
    var start by remember(tick) { mutableFloatStateOf(cb.getBrushBlurStart().toFloat()) }
    var middle by remember(tick) { mutableFloatStateOf(cb.getBrushBlurMiddle().toFloat()) }
    var end by remember(tick) { mutableFloatStateOf(cb.getBrushBlurEnd().toFloat()) }
    var jitter by remember(tick) { mutableFloatStateOf(cb.getBrushBlurJitter().toFloat()) }

    Column(modifier.clip(RoundedCornerShape(6.dp)).background(Color.White)) {
        Row(
            Modifier.fillMaxWidth().height(44.dp).clickable(onClick = onBack).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UiGlyph("chevron_left", InkText, Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(BrushCatalog.label(style), color = InkText, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Back to list", color = MutedText, fontSize = 12.sp)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("Fade · Blurring shape", color = InkText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Off", "Normal", "Solid", "Outer", "Inner").forEach { option ->
                    val chosen = shape == option
                    Box(
                        Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (chosen) Color(0xFFDCE8F8) else Color(0xFFEDEDED))
                            .border(1.dp, if (chosen) Color(0xFF3978C5) else Color(0xFFC4C4C4), RoundedCornerShape(6.dp))
                            .clickable { shape = option; cb.setBrushBlurShape(option) },
                        contentAlignment = Alignment.Center
                    ) { Text(option, color = if (chosen) Color(0xFF245C9D) else MutedText, fontSize = 11.sp, maxLines = 1) }
                }
            }
            DetailSlider("Blurring degree", blur) { blur = it; cb.setBrushBlur(it.toInt()) }
            DetailSlider("Blurring of start", start) { start = it; cb.setBrushBlurStart(it.toInt()) }
            DetailSlider("Blurring of middle", middle) { middle = it; cb.setBrushBlurMiddle(it.toInt()) }
            DetailSlider("Blurring of end", end) { end = it; cb.setBrushBlurEnd(it.toInt()) }
            DetailSlider("Jitter blurring", jitter) { jitter = it; cb.setBrushBlurJitter(it.toInt()) }
            Spacer(Modifier.height(6.dp))
            Text(
                if (showAdvanced) "Hide advanced parameters" else "Advanced parameters",
                Modifier.clickable { showAdvanced = !showAdvanced }.padding(vertical = 6.dp),
                color = Color(0xFF245C9D), fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
            if (showAdvanced) {
                cb.brushCanvas?.let { AdvancedBrushParameters(it) }
            }
        }
    }
}

@Composable
private fun DetailSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(label, Modifier.weight(1f), color = InkText, fontSize = 12.sp)
        Text("${value.toInt()}%", color = MutedText, fontSize = 12.sp)
    }
    IbisSlider(
        value = value.coerceIn(0f, 100f), range = 0f..100f, onChange = onChange,
        fill = SliderBlue, checker = false, modifier = Modifier.fillMaxWidth().height(24.dp)
    )
}

// ─────────────────────────────────────────────────── advanced parameters ───────────────────────────────────────────────────

@Composable
private fun AdvancedBrushParameters(c: MemeCanvasView) {
    AdvancedSlider("Brush size", c.brushSize.toInt(), 2, 200, " px") { c.brushSize = it.toFloat() }
    AdvancedSlider("Brush opacity", c.brushOpacity, 1, 100, "%") { c.brushOpacity = it }
    AdvancedSlider("Edge hardness", c.brushHardness, 0, 100, "%") { c.brushHardness = it }
    AdvancedHeading("BRUSH SHAPE & SPACING")
    AdvancedChoice("Stamp shape", listOf("Round", "Square", "Diamond", "Star"), c.brushStampShape) { c.brushStampShape = it }
    AdvancedSlider("Stamp spacing", c.brushStampSpacingPct, 5, 200, "% of size") { c.brushStampSpacingPct = it }
    AdvancedSlider("Shape aspect ratio", c.brushStampAspectPct, 25, 200, "%") { c.brushStampAspectPct = it }
    AdvancedSlider("Shape angle", c.brushStampAngleDeg, 0, 359, "°") { c.brushStampAngleDeg = it }
    AdvancedHeading("JITTER & PARTICLES")
    AdvancedSlider("Position jitter", c.brushPositionJitterPct, 0, 100, "% of size") { c.brushPositionJitterPct = it }
    AdvancedSlider("Thickness jitter", c.brushThicknessJitterPct, 0, 100, "%") { c.brushThicknessJitterPct = it }
    AdvancedSlider("Opacity jitter", c.brushOpacityJitterPct, 0, 100, "%") { c.brushOpacityJitterPct = it }
    AdvancedSlider("Angle jitter", c.brushAngleJitterDeg, 0, 180, "°") { c.brushAngleJitterDeg = it }
    AdvancedSlider("Particle density", c.brushParticleDensityPct, 10, 300, "%") { c.brushParticleDensityPct = it }
    AdvancedHeading("NATURAL MEDIA")
    AdvancedChoice("Painting medium", NaturalMediaEngine.modes.toList(), c.naturalMediaMode) { c.naturalMediaMode = it }
    AdvancedSlider("Wetness", c.naturalMediaWetnessPct, 0, 100, "%") { c.naturalMediaWetnessPct = it }
    AdvancedSlider("Pigment load", c.naturalMediaPigmentPct, 0, 100, "%") { c.naturalMediaPigmentPct = it }
    AdvancedSlider("Paper / bristle grain", c.naturalMediaPaperGrainPct, 0, 100, "%") { c.naturalMediaPaperGrainPct = it }
    AdvancedSlider("Canvas color pickup (oil)", c.naturalMediaColorPickupPct, 0, 100, "%") { c.naturalMediaColorPickupPct = it }
    AdvancedNote("Watercolor creates soft pigment diffusion and pooled edges; Oil Paint adds bristle breakup and optional color pickup; Dry Brush creates textured gaps.")
    AdvancedHeading("BRUSH TEXTURE")
    AdvancedChoice("Texture pattern", com.memelab.editor.tools.BrushTextureEngine.patterns.toList(), c.brushTexturePattern) { c.brushTexturePattern = it }
    AdvancedSlider("Texture opacity", c.brushTextureOpacityPct, 0, 100, "%") { c.brushTextureOpacityPct = it }
    AdvancedSlider("Texture scale", c.brushTextureScalePct, 10, 400, "%") { c.brushTextureScalePct = it }
    AdvancedSlider("Texture angle", c.brushTextureAngleDeg, 0, 359, "°") { c.brushTextureAngleDeg = it }
    AdvancedToggle("Texture moves with the brush", c.brushTextureMovesWithBrush) { c.brushTextureMovesWithBrush = it }
    AdvancedToggle("Texture antialiasing", c.brushTextureAntialias) { c.brushTextureAntialias = it }
    AdvancedToggle("Invert texture", c.brushTextureInverted) { c.brushTextureInverted = it }
    AdvancedNote("Textures are applied as alpha masks when the stroke is committed. Solid keeps the original brush. Paper, Canvas, Grain, Noise, Crosshatch, Dots and Fibers create different surface effects.")
    AdvancedNote("Round keeps continuous strokes. Square, Diamond and Star place repeated stamps along the stroke path. Spacing controls the gap; density adds or removes stamps. Jitter randomizes each stamp's position, size, opacity and angle. Zero jitter keeps stamps uniform.")
    AdvancedHeading("START / END DYNAMICS")
    AdvancedSlider("Start thickness", c.brushStartThicknessPct, 1, 200, "%") { c.brushStartThicknessPct = it }
    AdvancedSlider("End thickness", c.brushEndThicknessPct, 1, 200, "%") { c.brushEndThicknessPct = it }
    AdvancedSlider("Start opacity", c.brushStartOpacityPct, 0, 100, "%") { c.brushStartOpacityPct = it }
    AdvancedSlider("End opacity", c.brushEndOpacityPct, 0, 100, "%") { c.brushEndOpacityPct = it }
    AdvancedSlider("Start fade length", c.brushStartFadePct, 0, 100, "%") { c.brushStartFadePct = it }
    AdvancedSlider("End fade length", c.brushEndFadePct, 0, 100, "%") { c.brushEndFadePct = it }
    AdvancedHeading("PRESSURE & SPEED DYNAMICS")
    AdvancedSlider("Pressure → thickness", c.brushPressureThicknessSensitivity, 0, 100, "%") { c.brushPressureThicknessSensitivity = it }
    AdvancedSlider("Pressure → opacity", c.brushPressureOpacitySensitivity, 0, 100, "%") { c.brushPressureOpacitySensitivity = it }
    AdvancedSlider("Speed → thickness", c.brushSpeedThicknessSensitivity, 0, 100, "%") { c.brushSpeedThicknessSensitivity = it }
    AdvancedSlider("Speed → opacity", c.brushSpeedOpacitySensitivity, 0, 100, "%") { c.brushSpeedOpacitySensitivity = it }
    AdvancedHeading("STYLUS PRO · TILT / AZIMUTH / CALIBRATION")
    AdvancedToggle("Tilt controls nib shape", c.stylusTiltEnabled) { c.stylusTiltEnabled = it }
    AdvancedSlider("Tilt response", c.stylusTiltResponsePct, 0, 100, "%") { c.stylusTiltResponsePct = it }
    AdvancedToggle("Azimuth controls brush direction", c.stylusAzimuthEnabled) { c.stylusAzimuthEnabled = it }
    AdvancedToggle("Stylus rotation controls brush direction", c.stylusRotationEnabled) { c.stylusRotationEnabled = it }
    var minimum by remember { mutableIntStateOf(c.stylusPressureMinimumPct) }
    var maximum by remember { mutableIntStateOf(c.stylusPressureMaximumPct) }
    AdvancedSlider("Pressure minimum", minimum, 0, 95, "%") {
        minimum = it; c.stylusPressureMinimumPct = it
        if (maximum <= it) { maximum = (it + 1).coerceAtMost(100); c.stylusPressureMaximumPct = maximum }
    }
    key(minimum, maximum) {
        AdvancedSlider("Pressure maximum", maximum, minimum + 1, 100, "%") { maximum = it; c.stylusPressureMaximumPct = it }
    }
    AdvancedSlider("Pressure curve", (c.stylusPressureCurve * 100).toInt(), 35, 250, "%") { c.stylusPressureCurve = it / 100f }
    AdvancedNote("Tilt and azimuth require a compatible stylus and device. Finger input keeps the existing behavior. Pressure calibration remaps the stylus's reported range before thickness and opacity dynamics are applied. A curve above 100% favors firmer pressure; below 100% responds more quickly to light pressure.")
    AdvancedNote("Pressure sensitivity responds to stylus pressure when supported; finger input uses the device-reported pressure. Speed sensitivity makes faster strokes thinner and/or lighter. Set each slider to 0% to disable that response. Changes apply to the next stroke.")
}

@Composable
private fun AdvancedSlider(label: String, initial: Int, min: Int, max: Int, suffix: String, apply: (Int) -> Unit) {
    var value by remember { mutableFloatStateOf(initial.coerceIn(min, max).toFloat()) }
    fun set(v: Float) {
        val next = v.coerceIn(min.toFloat(), max.toFloat())
        val changed = next.toInt() != value.toInt()
        value = next
        if (changed) apply(next.toInt())
    }
    Row(Modifier.fillMaxWidth().padding(top = 7.dp)) {
        Text(label, Modifier.weight(1f), color = InkText, fontSize = 12.sp)
        Text("${value.toInt()}$suffix", color = MutedText, fontSize = 12.sp)
    }
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        StepButton(plus = false) { set(value.toInt() - 1f) }
        IbisSlider(value, min.toFloat()..max.toFloat(), { set(it) }, SliderBlue, false, Modifier.weight(1f).padding(horizontal = 4.dp))
        StepButton(plus = true) { set(value.toInt() + 1f) }
    }
}

@Composable
private fun AdvancedHeading(text: String) {
    Text(text, Modifier.padding(top = 14.dp, bottom = 2.dp), color = InkText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun AdvancedNote(text: String) {
    Text(text, Modifier.padding(top = 8.dp), color = MutedText, fontSize = 12.sp)
}

@Composable
private fun AdvancedToggle(label: String, initial: Boolean, apply: (Boolean) -> Unit) {
    var checked by remember { mutableStateOf(initial) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = InkText, fontSize = 12.sp)
        Switch(checked, { checked = it; apply(it) })
    }
}

@Composable
private fun AdvancedChoice(label: String, options: List<String>, initial: String, apply: (String) -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    var open by remember { mutableStateOf(false) }
    Text(label, Modifier.padding(top = 5.dp), color = InkText, fontSize = 12.sp)
    Box {
        Text("$selected  ▾", Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 10.dp), color = Color(0xFF245C9D), fontSize = 13.sp)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { selected = option; open = false; apply(option) })
            }
        }
    }
}

// ─────────────────────────────────────────────────── pinned controls ───────────────────────────────────────────────────────

@Composable
private fun QuickControl(
    title: String, readout: String, value: Float, range: ClosedFloatingPointRange<Float>,
    fill: Color?, checker: Boolean, step: Float, onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = Color(0xFFEBEBEB), fontSize = 18.sp)
            Text(readout, color = Color(0xFFD7D7D7), fontSize = 15.sp)
        }
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            StepButton(plus = false) { onChange((value - step).coerceIn(range.start, range.endInclusive)) }
            IbisSlider(value, range, onChange, fill, checker, Modifier.weight(1f).padding(horizontal = 4.dp))
            StepButton(plus = true) { onChange((value + step).coerceIn(range.start, range.endInclusive)) }
        }
    }
}

// ───────────────────────────────────────────── stroke sample + glyph drawing ───────────────────────────────────────────────

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBrushChecker(cell: Float) {
    var row = 0
    var y = 0f
    while (y < size.height) {
        var col = 0
        var x = 0f
        while (x < size.width) {
            drawRect(if ((row + col) % 2 == 0) Color.White else Color(0xFFE2E2E2), Offset(x, y), Size(cell, cell))
            x += cell; col++
        }
        y += cell; row++
    }
}

/** Draws an S-shaped sample stroke in the character of [style]. Mirrors the look of the old library preview view. */
@Composable
internal fun BrushStrokeSample(style: BrushStyle, color: Color, thickness: Float, opacityPct: Int, modifier: Modifier = Modifier, maxFrac: Float = 0.42f) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val d = density
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            val argb = color.toArgb()
            val opacity = opacityPct.coerceIn(1, 100) * 255 / 100
            val sw = (thickness * 0.22f * d).coerceIn(2f * d, h * maxFrac)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = argb; alpha = opacity
                this.style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeWidth = sw
            }
            val cy = h * 0.53f
            val p0x = w * 0.08f; val p0y = cy + h * 0.12f
            val c1x = w * 0.30f; val c1y = h * 0.04f
            val c2x = w * 0.58f; val c2y = h * 0.94f
            val p3x = w * 0.92f; val p3y = cy - h * 0.10f
            val path = android.graphics.Path().apply { moveTo(p0x, p0y); cubicTo(c1x, c1y, c2x, c2y, p3x, p3y) }
            fun dash(vararg v: Float) = android.graphics.DashPathEffect(v.map { it * d }.toFloatArray(), 0f)

            when (style) {
                BrushStyle.AIRBRUSH, BrushStyle.SOFT -> {
                    paint.maskFilter = android.graphics.BlurMaskFilter(max(h * 0.10f, 2f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                    paint.strokeWidth = h * 0.30f
                }
                BrushStyle.CHALK, BrushStyle.PENCIL, BrushStyle.SOFT_PENCIL, BrushStyle.COLORED_PENCIL, BrushStyle.CHARCOAL, BrushStyle.GRAIN, BrushStyle.ROUGH, BrushStyle.SLICED_LINE, BrushStyle.SKETCH_PENCIL, BrushStyle.COARSE_PENCIL, BrushStyle.VINTAGE_TILT_MESH -> {
                    paint.alpha = (opacity * 0.72f).toInt(); paint.strokeWidth = max(h * 0.20f, 2f); paint.pathEffect = dash(4f, 2f, 1f, 2f)
                }
                BrushStyle.DRY_BRUSH -> { paint.strokeWidth = h * 0.25f; paint.pathEffect = dash(4f, 2f, 1f, 2f) }
                BrushStyle.DOTS, BrushStyle.PARTICLES, BrushStyle.TRIANGLE_STAMP -> { paint.strokeWidth = h * 0.15f; paint.pathEffect = dash(1f, 5f) }
                BrushStyle.CALLIGRAPHY -> { paint.strokeWidth = h * 0.35f; paint.strokeCap = android.graphics.Paint.Cap.SQUARE }
                BrushStyle.NEON -> { paint.strokeWidth = h * 0.22f; paint.setShadowLayer(h * 0.18f, 0f, 0f, argb) }
                BrushStyle.MARKER -> { paint.strokeWidth = h * 0.27f; paint.alpha = (opacity * 0.55f).toInt() }
                BrushStyle.BLURRING_MARKER -> { paint.strokeWidth = h * 0.29f; paint.alpha = (opacity * 0.72f).toInt(); paint.maskFilter = android.graphics.BlurMaskFilter(h * 0.11f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
                BrushStyle.FELT_TIP -> { paint.strokeWidth = h * 0.24f }
                BrushStyle.WATERCOLOR -> {
                    paint.strokeWidth = h * 0.34f; paint.alpha = (opacity * 0.38f).toInt()
                    paint.maskFilter = android.graphics.BlurMaskFilter(h * 0.07f, android.graphics.BlurMaskFilter.Blur.NORMAL)
                }
                BrushStyle.OIL_PAINT -> { paint.strokeWidth = h * 0.36f; paint.pathEffect = android.graphics.DiscretePathEffect(4f * d, 1.5f * d) }
                BrushStyle.FLAT_BRUSH -> { paint.strokeWidth = h * 0.38f; paint.strokeCap = android.graphics.Paint.Cap.SQUARE }
                BrushStyle.SPLATTER -> { paint.strokeWidth = h * 0.19f; paint.pathEffect = android.graphics.DiscretePathEffect(5f * d, 3f * d) }
                BrushStyle.PIXEL_BRUSH -> { paint.strokeWidth = h * 0.22f; paint.isAntiAlias = false; paint.strokeCap = android.graphics.Paint.Cap.SQUARE }
                BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED, BrushStyle.TECHNICAL_PEN, BrushStyle.MONOLINE -> { paint.strokeWidth = min(sw, h * 0.12f) }
                else -> Unit
            }

            if (style in BrushCatalog.tapered) {
                // Variable-width ribbon: thin at both ends, full width in the middle (Dip Pen look).
                val n = 40
                val lx = FloatArray(n + 1); val ly = FloatArray(n + 1)
                val rx = FloatArray(n + 1); val ry = FloatArray(n + 1)
                for (i in 0..n) {
                    val t = i / n.toFloat()
                    val u = 1f - t
                    val x = u * u * u * p0x + 3 * u * u * t * c1x + 3 * u * t * t * c2x + t * t * t * p3x
                    val y = u * u * u * p0y + 3 * u * u * t * c1y + 3 * u * t * t * c2y + t * t * t * p3y
                    val dx = 3 * u * u * (c1x - p0x) + 6 * u * t * (c2x - c1x) + 3 * t * t * (p3x - c2x)
                    val dy = 3 * u * u * (c1y - p0y) + 6 * u * t * (c2y - c1y) + 3 * t * t * (p3y - c2y)
                    val len = max(sqrt(dx * dx + dy * dy), 0.001f)
                    val nx = -dy / len; val ny = dx / len
                    val k = sin(PI * t).toFloat().coerceAtLeast(0f).pow(0.6f)
                    val half = sw * (0.12f + 0.88f * k) / 2f
                    lx[i] = x + nx * half; ly[i] = y + ny * half
                    rx[i] = x - nx * half; ry[i] = y - ny * half
                }
                val ribbon = android.graphics.Path()
                ribbon.moveTo(lx[0], ly[0])
                for (i in 1..n) ribbon.lineTo(lx[i], ly[i])
                for (i in n downTo 0) ribbon.lineTo(rx[i], ry[i])
                ribbon.close()
                paint.style = android.graphics.Paint.Style.FILL
                nc.drawPath(ribbon, paint)
            } else {
                nc.drawPath(path, paint)
            }
        }
    }
}

/** Small monochrome icons drawn with Canvas so the panel has no icon-library dependency. */
@Composable
private fun UiGlyph(name: String, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = (w * 0.09f).coerceAtLeast(1.6f)
        val line = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(w * x, h * y)
        when (name) {
            "plus" -> {
                drawLine(tint, p(.2f, .5f), p(.8f, .5f), sw * 1.2f, cap = StrokeCap.Round)
                drawLine(tint, p(.5f, .2f), p(.5f, .8f), sw * 1.2f, cap = StrokeCap.Round)
            }
            "check" -> drawPath(Path().apply { moveTo(w * .2f, h * .55f); lineTo(w * .42f, h * .76f); lineTo(w * .82f, h * .26f) }, tint, style = Stroke(sw * 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            "chevron_right" -> drawPath(Path().apply { moveTo(w * .36f, h * .16f); lineTo(w * .66f, h * .5f); lineTo(w * .36f, h * .84f) }, tint, style = Stroke(sw * 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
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
                drawCircle(PanelGray, w * .16f, p(.5f, .5f))
            }
            "chevron_left" -> drawPath(Path().apply { moveTo(w * .64f, h * .16f); lineTo(w * .34f, h * .5f); lineTo(w * .64f, h * .84f) }, tint, style = Stroke(sw * 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            "more" -> listOf(.2f, .5f, .8f).forEach { drawCircle(tint, sw * 1.0f, p(.5f, it)) }
            "search" -> {
                drawCircle(tint, w * .27f, p(.43f, .43f), style = Stroke(sw * 1.2f))
                drawLine(tint, p(.63f, .63f), p(.86f, .86f), sw * 1.4f, cap = StrokeCap.Round)
            }
            "lock", "unlock" -> {
                val open = name == "unlock"
                val lift = if (open) h * .08f else 0f
                drawRoundRect(tint, Offset(w * .2f, h * .46f), Size(w * .6f, h * .42f), androidx.compose.ui.geometry.CornerRadius(w * .08f), style = Fill)
                drawArc(tint, 180f, 180f, false, Offset(w * .32f, h * .12f - lift), Size(w * .36f, h * .44f), style = line)
                drawLine(tint, p(.32f, .34f - lift / h), p(.32f, .47f), sw, cap = StrokeCap.Round)
                if (!open) drawLine(tint, p(.68f, .34f), p(.68f, .47f), sw, cap = StrokeCap.Round)
            }
            "all" -> {
                listOf(.24f to .40f, .5f to .22f, .76f to .52f).forEach { (x, top) ->
                    drawLine(tint, p(x, top + .14f), p(x, .86f), sw * 1.6f, cap = StrokeCap.Round)
                    drawCircle(tint, sw * 0.9f, p(x, top))
                }
            }
            "simple" -> drawPath(Path().apply { moveTo(w * .10f, h * .66f); cubicTo(w * .28f, h * .15f, w * .42f, h * .95f, w * .56f, h * .45f); cubicTo(w * .66f, h * .12f, w * .82f, h * .5f, w * .92f, h * .3f) }, tint, style = Stroke(sw * 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            "sketch" -> {
                drawPath(Path().apply { moveTo(w * .5f, h * .12f); lineTo(w * .84f, h * .82f); lineTo(w * .16f, h * .82f); close() }, tint, style = Fill)
            }
            "comic" -> {
                drawRect(tint, p(.16f, .16f), Size(w * .68f, h * .68f), style = Stroke(sw * 1.2f, join = StrokeJoin.Round))
                drawLine(tint, p(.5f, .16f), p(.5f, .84f), sw, cap = StrokeCap.Butt)
                drawLine(tint, p(.5f, .5f), p(.84f, .5f), sw, cap = StrokeCap.Butt)
            }
            "ink" -> {
                drawPath(Path().apply { moveTo(w * .5f, h * .08f); lineTo(w * .82f, h * .52f); lineTo(w * .5f, h * .92f); lineTo(w * .18f, h * .52f); close() }, tint, style = Fill)
                drawCircle(Color(0xFF000000).copy(alpha = 0.55f), sw * 1.0f, p(.5f, .55f))
            }
            "vector" -> {
                drawPath(Path().apply { moveTo(w * .16f, h * .74f); cubicTo(w * .28f, h * .16f, w * .72f, h * .16f, w * .84f, h * .74f) }, tint, style = Stroke(sw * 1.2f, cap = StrokeCap.Round))
                drawRect(tint, p(.08f, .68f), Size(w * .16f, h * .16f), style = Fill)
                drawRect(tint, p(.76f, .68f), Size(w * .16f, h * .16f), style = Fill)
            }
            "airbrush" -> {
                drawRect(tint, p(.56f, .08f), Size(w * .30f, h * .22f), style = Fill)
                listOf(.18f to .52f, .38f to .46f, .58f to .52f, .78f to .46f, .28f to .72f, .48f to .78f, .68f to .72f, .2f to .88f, .6f to .9f)
                    .forEach { (x, y) -> drawCircle(tint, sw * 0.75f, p(x, y)) }
            }
            "watercolor" -> drawPath(Path().apply { moveTo(w * .5f, h * .08f); cubicTo(w * .98f, h * .55f, w * .84f, h * .92f, w * .5f, h * .92f); cubicTo(w * .16f, h * .92f, w * .02f, h * .55f, w * .5f, h * .08f); close() }, tint, style = Fill)
            else -> Unit
        }
    }
}

// ──────────────────────────────────────────────────── Eraser selector ────────────────────────────────────────────────────────
// Same family as the Brush selector: preview card, eraser type list with ">" detail page, pinned Thickness / Opacity.

/** Eraser tip settings that live outside the shared size/opacity callbacks. Implemented by MainActivity. */
interface EraserAccess {
    var hardness: Int      // 0..100 (100 = hard edge)
    var shape: String      // "Round" | "Square"
}

private data class EraserType(val label: String, val shape: String, val hardness: Int)

private val EraserTypes = listOf(
    EraserType("Eraser (Hard)", "Round", 100),
    EraserType("Eraser (Soft)", "Round", 25),
    EraserType("Square (Hard)", "Square", 100),
    EraserType("Square (Soft)", "Square", 25)
)

@Composable
internal fun EraserSelectorPanel(vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    val access = cb.eraserAccess ?: return
    var size by remember { mutableFloatStateOf(cb.getToolSize() ?: 36f) }
    var opacity by remember { mutableFloatStateOf((cb.getToolOpacity() ?: 100).toFloat()) }
    var hardness by remember { mutableIntStateOf(access.hardness) }
    var shape by remember { mutableStateOf(access.shape) }
    var detail by remember { mutableStateOf(false) }
    val maxSize = cb.getToolSizeMax()
    val square = shape.equals("Square", ignoreCase = true)
    val currentLabel = EraserTypes.firstOrNull { it.shape.equals(shape, true) && ((it.hardness >= 60) == (hardness >= 60)) }?.label ?: "Eraser"

    fun pick(t: EraserType) {
        shape = t.shape; hardness = t.hardness
        access.shape = t.shape; access.hardness = t.hardness
    }

    Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Eraser", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable { vm.closePopover() }.semantics { contentDescription = "Done" },
                contentAlignment = Alignment.Center
            ) { UiGlyph("check", Color.White, Modifier.size(24.dp)) }
        }

        // Live preview card
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
            Canvas(Modifier.matchParentSize()) { drawBrushChecker(8.dp.toPx()) }
            EraserStrokeSample(size, opacity.toInt(), hardness, square, Modifier.matchParentSize().padding(bottom = 14.dp), 0.5f)
            Text(
                currentLabel, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp),
                color = Color.Black, fontSize = 16.sp, maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))

        // Type list <-> detail page
        Box(Modifier.fillMaxWidth().height(204.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)) {
            if (!detail) {
                Column(Modifier.fillMaxSize()) {
                    EraserTypes.forEach { t ->
                        val selected = t.label == currentLabel
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().height(50.dp).background(if (selected) RowSelected else Color.White)
                                    .clickable { pick(t) }.padding(start = 8.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                    EraserStrokeSample(
                                        if (selected) size else 36f, 100, t.hardness, t.shape.equals("Square", true),
                                        Modifier.fillMaxSize().padding(bottom = 8.dp), 0.34f
                                    )
                                    Text(t.label, Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp), color = InkText, fontSize = 13.sp, maxLines = 1)
                                    if (selected) Text(formatSize(size), Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = 6.dp), color = MutedText, fontSize = 12.sp)
                                }
                                RoundAction("chevron_right", InkText, "Eraser settings") { pick(t); detail = true }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().height(44.dp).clickable { detail = false }.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UiGlyph("chevron_left", InkText, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(currentLabel, Modifier.weight(1f), color = InkText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("Back to list", color = MutedText, fontSize = 12.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                        DetailSlider("Edge hardness", hardness.toFloat()) { hardness = it.toInt(); access.hardness = hardness }
                        Text("Tip shape", Modifier.padding(top = 10.dp, bottom = 4.dp), color = InkText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Round", "Square").forEach { option ->
                                val chosen = shape.equals(option, true)
                                Box(
                                    Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(6.dp))
                                        .background(if (chosen) Color(0xFFDCE8F8) else Color(0xFFEDEDED))
                                        .border(1.dp, if (chosen) Color(0xFF3978C5) else Color(0xFFC4C4C4), RoundedCornerShape(6.dp))
                                        .clickable { shape = option; access.shape = option },
                                    contentAlignment = Alignment.Center
                                ) { Text(option, color = if (chosen) Color(0xFF245C9D) else MutedText, fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        // Pinned Thickness / Opacity
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ControlsBg).padding(horizontal = 12.dp, vertical = 4.dp)) {
            val step = if (size < 10f) 0.1f else 1f
            QuickControl(
                "Thickness", "${formatSize(size)}px", size.coerceIn(1f, maxSize), 1f..maxSize, SliderBlue, false, step
            ) { size = it; cb.setToolSize(it) }
            QuickControl(
                "Opacity", "${opacity.toInt()}%", opacity.coerceIn(1f, 100f), 1f..100f, null, true, 1f
            ) { opacity = it.coerceIn(1f, 100f); cb.setToolOpacity(opacity.toInt()) }
        }
    }
}

/** Constant-width sample stroke for the eraser: soft edge blurs it, Square tip gives blunt ends. */
@Composable
private fun EraserStrokeSample(thickness: Float, opacityPct: Int, hardness: Int, square: Boolean, modifier: Modifier, maxFrac: Float) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val d = density
        drawIntoCanvas { c ->
            val sw = (thickness * 0.22f * d).coerceIn(2f * d, h * maxFrac)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = 0xFF4A4A4A.toInt()
                alpha = opacityPct.coerceIn(1, 100) * 255 / 100
                this.style = android.graphics.Paint.Style.STROKE
                strokeCap = if (square) android.graphics.Paint.Cap.SQUARE else android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeWidth = sw
            }
            if (hardness < 100) {
                paint.maskFilter = android.graphics.BlurMaskFilter(max(2f, sw * (100 - hardness) / 100f * 0.6f), android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            val cy = h * 0.53f
            val path = android.graphics.Path().apply {
                moveTo(w * 0.08f, cy + h * 0.12f)
                cubicTo(w * 0.30f, h * 0.04f, w * 0.58f, h * 0.94f, w * 0.92f, cy - h * 0.10f)
            }
            c.nativeCanvas.drawPath(path, paint)
        }
    }
}



/** Healing / Clone settings are backed by the existing shared canvas engine. */
interface HealingCloneAccess {
    var strength: Int
    var edgeFeather: Int
    fun resetSource()
}

@Composable
internal fun HealingCloneSelectorPanel(
    vm: EditorViewModel,
    cb: EditorShellCallbacks,
    access: HealingCloneAccess?,
    modifier: Modifier = Modifier
) {
    if (access == null) return
    val healing = vm.state.activeTool == "healing"
    val title = if (healing) "Healing" else "Clone Stamp"
    var brushSize by remember(vm.state.activeTool) { mutableFloatStateOf(cb.getToolSize() ?: 48f) }
    var strength by remember(vm.state.activeTool) { mutableFloatStateOf(access.strength.toFloat()) }
    var feather by remember(vm.state.activeTool) { mutableFloatStateOf(access.edgeFeather.toFloat()) }
    val maxSize = cb.getToolSizeMax()

    Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.size(34.dp).clip(CircleShape).clickable {
                access.resetSource()
            }.semantics { contentDescription = "Reset source point" }, contentAlignment = Alignment.Center) {
                Text("↺", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.size(34.dp).clip(CircleShape).clickable { vm.closePopover() }.semantics { contentDescription = "Done" }, contentAlignment = Alignment.Center) {
                UiGlyph("check", Color.White, Modifier.size(24.dp))
            }
        }

        // Live preview card follows the same white preview-card treatment as Eraser.
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
            Canvas(Modifier.matchParentSize()) {
                drawBrushChecker(8.dp.toPx())
                val cx = size.width * .5f
                val cy = size.height * .43f
                val radius = (brushSize.coerceAtLeast(2f) * .20f).dp.toPx().coerceIn(8.dp.toPx(), 25.dp.toPx())
                drawCircle(Color(0xFF3978C5).copy(alpha = .14f), radius * 1.45f, Offset(cx, cy))
                drawCircle(Color(0xFF3978C5), radius, Offset(cx, cy), style = Stroke(2.dp.toPx()))
                drawCircle(Color(0xFF3978C5), 2.5.dp.toPx(), Offset(cx, cy))
            }
            Text(if (healing) "Repair brush preview" else "Source-based copy brush", Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp), color = Color.Black, fontSize = 14.sp)
        }
        Spacer(Modifier.height(8.dp))

        // Settings card retains the existing engine's feather and source-point behavior.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(if (healing) "REPAIR SETTINGS" else "CLONE SETTINGS", color = InkText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (healing) "Source" else "Source point", Modifier.weight(1f), color = InkText, fontSize = 12.sp)
                Text(if (healing) "Tap a clean area, then paint to repair" else "Tap to set, then paint to copy", color = MutedText, fontSize = 10.sp, maxLines = 2)
            }
            Spacer(Modifier.height(6.dp))
            Text("Edge feather", color = InkText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IbisSlider(feather, 0f..100f, { feather = it; access.edgeFeather = it.toInt() }, SliderBlue, false, Modifier.weight(1f).height(26.dp))
                Text("${feather.toInt()}%", Modifier.width(42.dp), color = MutedText, fontSize = 12.sp)
            }
            Box(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFEDEDED)).clickable { access.resetSource() }, contentAlignment = Alignment.Center) {
                Text("Reset source point", color = InkText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(8.dp))

        // Pinned primary controls use the same dark tray and custom slider style as Eraser.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ControlsBg).padding(horizontal = 12.dp, vertical = 5.dp)) {
            val sizeStep = if (brushSize < 10f) .1f else 1f
            QuickControl("Thickness", "${formatSize(brushSize)}px", brushSize.coerceIn(2f, maxSize), 2f..maxSize, SliderBlue, false, sizeStep) {
                brushSize = it; cb.setToolSize(it)
            }
            QuickControl("Strength", "${strength.toInt()}%", strength.coerceIn(1f, 100f), 1f..100f, null, true, 1f) {
                strength = it; access.strength = it.toInt()
            }
        }
    }
}

/** Magic Wand settings are backed directly by the existing canvas selection engine. */
interface SelectByColorAccess {
    var tolerance: Int
    fun reset()
}

@Composable
internal fun SelectByColorSelectorPanel(vm: EditorViewModel, access: SelectByColorAccess?, modifier: Modifier = Modifier) {
    if (access == null) return
    var tolerance by remember { mutableFloatStateOf(access.tolerance.toFloat()) }
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Select by Color", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.size(34.dp).clip(CircleShape).clickable { access.reset(); tolerance = access.tolerance.toFloat() }, contentAlignment = Alignment.Center) {
                Text("↺", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.size(34.dp).clip(CircleShape).clickable { vm.closePopover() }.semantics { contentDescription = "Done" }, contentAlignment = Alignment.Center) {
                UiGlyph("check", Color.White, Modifier.size(24.dp))
            }
        }
        // Preview card follows the same white preview-card treatment as Eraser.
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
            Canvas(Modifier.matchParentSize()) {
                val cell = 8.dp.toPx()
                var y = 0f; var row = 0
                while (y < size.height) { var x = 0f; var col = 0; while (x < size.width) { drawRect(if ((row + col) % 2 == 0) Color(0xFFF8F8F8) else Color(0xFFE5E5E5), Offset(x,y), Size(cell,cell)); x += cell; col++ }; y += cell; row++ }
                val colors = listOf(Color(0xFF3978C5), Color(0xFFFFB547), Color(0xFF68A96B), Color(0xFFCE6B83))
                colors.forEachIndexed { i, color ->
                    val left = size.width * (.17f + i * .18f)
                    drawCircle(color, size.height * .22f, Offset(left, size.height * .42f))
                    if (i == 1) drawCircle(Color(0xFF245C9D), size.height * .29f, Offset(left, size.height * .42f), style = Stroke(2.dp.toPx()))
                }
                drawRoundRect(Color(0xFF3978C5).copy(alpha = .13f), Offset(size.width*.53f, size.height*.14f), Size(size.width*.35f, size.height*.57f), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                drawRoundRect(Color(0xFF3978C5), Offset(size.width*.53f, size.height*.14f), Size(size.width*.35f, size.height*.57f), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()), style=Stroke(1.5.dp.toPx(), pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),3.dp.toPx()))))
            }
            Text("Select matching colors across the image", Modifier.align(Alignment.BottomStart).padding(start=10.dp, bottom=4.dp), color=Color.Black, fontSize=13.sp)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal=12.dp, vertical=9.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("SELECTION OPTIONS", color=InkText, fontSize=12.sp, fontWeight=FontWeight.Bold)
            Text("Tap any pixel on the canvas. All visible matching colors are added to the current selection.", color=MutedText, fontSize=12.sp)
            Text("Tolerance controls how different a pixel's color can be from the sampled color.", color=MutedText, fontSize=11.sp)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ControlsBg).padding(horizontal=12.dp, vertical=5.dp)) {
            QuickControl("Tolerance", "${tolerance.toInt()}%", tolerance, 0f..100f, SliderBlue, false, 1f) { tolerance = it; access.tolerance = it.toInt() }
        }
    }
}

interface MagicWandAccess {
    var tolerance: Int
    var expansion: Int
    var gapRecognition: Int
    var recognizeUnpainted: Boolean
    var continuous: Boolean
    var boundary: String
    var reference: String
    var selectionMode: String
    fun reset()
}

@Composable
internal fun MagicWandSelectorPanel(vm: EditorViewModel, access: MagicWandAccess?, modifier: Modifier = Modifier) {
    if (access == null) return
    var tolerance by remember { mutableFloatStateOf(access.tolerance.toFloat()) }
    var expansion by remember { mutableFloatStateOf(access.expansion.toFloat()) }
    var gap by remember { mutableFloatStateOf(access.gapRecognition.toFloat()) }
    var unpainted by remember { mutableStateOf(access.recognizeUnpainted) }
    var continuous by remember { mutableStateOf(access.continuous) }
    var boundary by remember { mutableStateOf(access.boundary) }
    var reference by remember { mutableStateOf(access.reference) }
    var mode by remember { mutableStateOf(access.selectionMode) }

    Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Magic Wand", Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.size(34.dp).clip(CircleShape).clickable { access.reset(); tolerance = access.tolerance.toFloat(); expansion = access.expansion.toFloat(); gap = access.gapRecognition.toFloat(); unpainted = access.recognizeUnpainted; continuous = access.continuous; boundary = access.boundary; reference = access.reference; mode = access.selectionMode }, contentAlignment = Alignment.Center) {
                Text("↺", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.size(34.dp).clip(CircleShape).clickable { vm.closePopover() }.semantics { contentDescription = "Done" }, contentAlignment = Alignment.Center) {
                UiGlyph("check", Color.White, Modifier.size(24.dp))
            }
        }

        // Preview card mirrors the Eraser panel's white live-preview card.
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
            Canvas(Modifier.matchParentSize()) {
                val cell = 8.dp.toPx()
                var y = 0f; var row = 0
                while (y < size.height) { var x = 0f; var col = 0; while (x < size.width) { drawRect(if ((row + col) % 2 == 0) Color(0xFFF8F8F8) else Color(0xFFE5E5E5), Offset(x,y), Size(cell,cell)); x += cell; col++ }; y += cell; row++ }
                val rect = androidx.compose.ui.geometry.Rect(size.width*.30f, size.height*.18f, size.width*.70f, size.height*.72f)
                drawRoundRect(Color(0xFF9CC7F4).copy(alpha=.48f), rect.topLeft, rect.size, androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()))
                drawRoundRect(Color(0xFF3978C5), rect.topLeft, rect.size, androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()), style=Stroke(2.dp.toPx(), pathEffect=PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(),4.dp.toPx()))))
                drawCircle(Color(0xFF3978C5), 3.dp.toPx(), Offset(size.width*.5f,size.height*.45f))
            }
            Text("Contiguous color selection", Modifier.align(Alignment.BottomStart).padding(start=10.dp, bottom=4.dp), color=Color.Black, fontSize=14.sp)
        }
        Spacer(Modifier.height(8.dp))

        // White settings card, matching the Eraser type/detail card.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).padding(horizontal=12.dp, vertical=8.dp), verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text("SELECTION OPTIONS", color=InkText, fontSize=12.sp, fontWeight=FontWeight.Bold)
            WandChoiceRow("Selection mode", listOf("Set", "Add", "Subtract"), mode) { mode = it; access.selectionMode = it }
            WandChoiceRow("Boundary", listOf("Color", "Opacity"), boundary) { boundary = it; access.boundary = it }
            WandChoiceRow("Reference", listOf("Current Layer", "Specific Layer", "Canvas"), reference) { reference = it; access.reference = it }
            WandToggleRow("Recognize unpainted areas", unpainted) { unpainted = it; access.recognizeUnpainted = it }
            WandToggleRow("Continuous selection", continuous) { continuous = it; access.continuous = it }
            Text("Drag across regions when continuous selection is enabled.", color=MutedText, fontSize=11.sp)
        }
        Spacer(Modifier.height(8.dp))

        // Pinned primary controls use the same dark control tray and slider language as Eraser.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ControlsBg).padding(horizontal=12.dp, vertical=5.dp)) {
            QuickControl("Tolerance", "${tolerance.toInt()}%", tolerance, 0f..100f, SliderBlue, false, 1f) { tolerance = it; access.tolerance = it.toInt() }
            QuickControl("Expand / Inset", "${expansion.toInt()} px", expansion, -8f..8f, null, false, 1f) { expansion = it; access.expansion = it.toInt() }
            QuickControl("Gap recognition", "${gap.toInt()} px", gap, 0f..4f, null, false, 1f) { gap = it; access.gapRecognition = it.toInt() }
        }
    }
}

@Composable
private fun WandChoiceRow(label: String, options: List<String>, selected: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color=InkText, fontSize=12.sp, fontWeight=FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().padding(top=4.dp), horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            options.forEach { option ->
                val chosen = option == selected
                Box(Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(6.dp)).background(if (chosen) Color(0xFFDCE8F8) else Color(0xFFEDEDED)).border(1.dp, if (chosen) Color(0xFF3978C5) else Color(0xFFC4C4C4), RoundedCornerShape(6.dp)).clickable { onPick(option) }, contentAlignment=Alignment.Center) {
                    Text(option, color=if (chosen) Color(0xFF245C9D) else MutedText, fontSize=11.sp, maxLines=1, overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun WandToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment=Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color=InkText, fontSize=12.sp)
        Switch(checked=checked, onCheckedChange=onChange)
    }
}

// ──────────────────────────────────────────────────── Smudge selector ────────────────────────────────────────────────────────
// Same family as the Brush / Eraser selectors: preview card, smudge type (texture) list with ">" detail page, pinned sliders.

/** Smudge settings that live outside the shared size/opacity callbacks. Implemented by MainActivity (writes to the canvas). */
interface SmudgeAccess {
    var strength: Int            // 1..100
    var hardness: Int            // 0..100 (100 = hard edge)
    var texture: SmudgeTexture
    var textureOpacity: Int      // 0..100
    var textureScale: Int        // 10..400
    var textureAngle: Int        // 0..359
    var textureMovement: Boolean
    var textureAntialias: Boolean
    var textureInverted: Boolean
    var pressureSensitivity: Int // 0..100
    var speedSensitivity: Int    // 0..100
}

private fun smudgeTypeLabel(t: SmudgeTexture): String =
    "Smudge (" + t.name.lowercase().replaceFirstChar { it.uppercase() } + ")"

// Shared pieces for the two-step (quick panel -> gear -> settings panel) layout used by Smudge and Blur, like the Bucket tool.

@Composable
private fun PanelHeader(title: String, onGear: (() -> Unit)?, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (onGear != null) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onGear).semantics { contentDescription = "$title settings" },
                contentAlignment = Alignment.Center
            ) { UiGlyph("gear", Color.White, Modifier.size(26.dp)) }
        }
        Box(
            Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onDone).semantics { contentDescription = "Done" },
            contentAlignment = Alignment.Center
        ) { UiGlyph("check", Color.White, Modifier.size(24.dp)) }
    }
}

@Composable
private fun PreviewCard(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp)).background(Color.White)) {
        Canvas(Modifier.matchParentSize()) { drawBrushChecker(8.dp.toPx()) }
        content()
    }
}

/** Step 2: the settings popup. Keeps the live preview on top; the settings scroll beneath it and never exceed the screen. */
@Composable
private fun SettingsShell(
    title: String, modifier: Modifier, onDone: () -> Unit,
    preview: @Composable BoxScope.() -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val maxH = (screenH - 160f).coerceAtLeast(320f).dp
    Column(modifier.heightIn(max = maxH).clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
        PanelHeader(title, null, onDone)
        PreviewCard(preview)
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
                .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            content = content
        )
    }
}

@Composable
private fun DetailSectionTitle(text: String) {
    Text(text, Modifier.padding(top = 10.dp, bottom = 4.dp), color = InkText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun DetailChip(label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(34.dp).clip(RoundedCornerShape(6.dp))
            .background(if (chosen) Color(0xFFDCE8F8) else Color(0xFFEDEDED))
            .border(1.dp, if (chosen) Color(0xFF3978C5) else Color(0xFFC4C4C4), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (chosen) Color(0xFF245C9D) else MutedText, fontSize = 12.sp, maxLines = 1) }
}

/** Pinned Thickness / Strength / Opacity block (same look as the Brush and Eraser panels). */
@Composable
private fun PinnedThreeControls(
    size: Float, maxSize: Float, strength: Float, opacity: Float,
    onSize: (Float) -> Unit, onStrength: (Float) -> Unit, onOpacity: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ControlsBg).padding(horizontal = 12.dp, vertical = 4.dp)) {
        val step = if (size < 10f) 0.1f else 1f
        QuickControl("Thickness", "${formatSize(size)}px", size.coerceIn(2f, maxSize), 2f..maxSize, SliderBlue, false, step, onSize)
        QuickControl("Strength", "${strength.toInt()}%", strength.coerceIn(1f, 100f), 1f..100f, SliderBlue, false, 1f) { onStrength(it.coerceIn(1f, 100f)) }
        QuickControl("Opacity", "${opacity.toInt()}%", opacity.coerceIn(1f, 100f), 1f..100f, null, true, 1f) { onOpacity(it.coerceIn(1f, 100f)) }
    }
}

@Composable
internal fun SmudgeSelectorPanel(vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    val access = cb.smudgeAccess ?: return
    var size by remember { mutableFloatStateOf(cb.getToolSize() ?: 36f) }
    var opacity by remember { mutableFloatStateOf((cb.getToolOpacity() ?: 100).toFloat()) }
    var strength by remember { mutableFloatStateOf(access.strength.toFloat()) }
    var hardness by remember { mutableFloatStateOf(access.hardness.toFloat()) }
    var texture by remember { mutableStateOf(access.texture) }
    var textureOpacity by remember { mutableFloatStateOf(access.textureOpacity.toFloat()) }
    var textureScale by remember { mutableFloatStateOf(access.textureScale.toFloat()) }
    var textureAngle by remember { mutableFloatStateOf(access.textureAngle.toFloat()) }
    var pressure by remember { mutableFloatStateOf(access.pressureSensitivity.toFloat()) }
    var speed by remember { mutableFloatStateOf(access.speedSensitivity.toFloat()) }
    var movement by remember { mutableStateOf(access.textureMovement) }
    var antialias by remember { mutableStateOf(access.textureAntialias) }
    var inverted by remember { mutableStateOf(access.textureInverted) }
    var settingsOpen by remember { mutableStateOf(false) }
    val maxSize = cb.getToolSizeMax()
    val currentLabel = smudgeTypeLabel(texture)

    fun pick(t: SmudgeTexture) { texture = t; access.texture = t }

    if (settingsOpen) {
        SettingsShell(
            title = "Smudge settings", modifier = modifier, onDone = { settingsOpen = false },
            preview = {
                SmudgeStrokeSample(size, opacity.toInt(), strength.toInt(), hardness.toInt(), texture, Modifier.matchParentSize().padding(bottom = 14.dp), 0.5f)
                Text(currentLabel, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp), color = Color.Black, fontSize = 16.sp, maxLines = 1)
            }
        ) {
            DetailValueSlider("Edge hardness", hardness, 0f..100f, "%") { hardness = it; access.hardness = it.toInt() }
            DetailSectionTitle("Texture")
            DetailValueSlider("Texture opacity", textureOpacity, 0f..100f, "%") { textureOpacity = it; access.textureOpacity = it.toInt() }
            DetailValueSlider("Texture scale", textureScale, 10f..400f, "%") { textureScale = it; access.textureScale = it.toInt() }
            DetailValueSlider("Texture angle", textureAngle, 0f..359f, "°") { textureAngle = it; access.textureAngle = it.toInt() }
            DetailToggle("Texture follows brush", movement) { movement = !movement; access.textureMovement = movement }
            DetailToggle("Texture antialiasing", antialias) { antialias = !antialias; access.textureAntialias = antialias }
            DetailToggle("Invert texture", inverted) { inverted = !inverted; access.textureInverted = inverted }
            DetailSectionTitle("Dynamics")
            DetailValueSlider("Pressure sensitivity", pressure, 0f..100f, "%") { pressure = it; access.pressureSensitivity = it.toInt() }
            DetailValueSlider("Speed sensitivity", speed, 0f..100f, "%") { speed = it; access.speedSensitivity = it.toInt() }
            Spacer(Modifier.height(6.dp))
        }
    } else {
        Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
            PanelHeader("Smudge", onGear = { settingsOpen = true }, onDone = { vm.closePopover() })
            PreviewCard {
                SmudgeStrokeSample(size, opacity.toInt(), strength.toInt(), hardness.toInt(), texture, Modifier.matchParentSize().padding(bottom = 14.dp), 0.5f)
                Text(currentLabel, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp), color = Color.Black, fontSize = 16.sp, maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))

            // Smudge type (texture) list
            Box(Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    SmudgeTexture.values().forEach { t ->
                        val selected = t == texture
                        Column(Modifier.fillMaxWidth()) {
                            Box(
                                Modifier.fillMaxWidth().height(50.dp).background(if (selected) RowSelected else Color.White)
                                    .clickable { pick(t) }.padding(start = 8.dp, end = 6.dp)
                            ) {
                                SmudgeStrokeSample(
                                    if (selected) size else 36f, 100, if (selected) strength.toInt() else 60, if (selected) hardness.toInt() else 55, t,
                                    Modifier.fillMaxSize().padding(bottom = 8.dp), 0.34f
                                )
                                Text(smudgeTypeLabel(t), Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp), color = InkText, fontSize = 13.sp, maxLines = 1)
                                if (selected) Text(formatSize(size), Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = 6.dp), color = MutedText, fontSize = 12.sp)
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            PinnedThreeControls(
                size, maxSize, strength, opacity,
                onSize = { size = it; cb.setToolSize(it) },
                onStrength = { strength = it; access.strength = it.toInt() },
                onOpacity = { opacity = it; cb.setToolOpacity(it.toInt()) }
            )
        }
    }
}

@Composable
private fun DetailValueSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, suffix: String, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(label, Modifier.weight(1f), color = InkText, fontSize = 12.sp)
        Text("${value.toInt()}$suffix", color = MutedText, fontSize = 12.sp)
    }
    IbisSlider(
        value = value.coerceIn(range.start, range.endInclusive), range = range, onChange = onChange,
        fill = SliderBlue, checker = false, modifier = Modifier.fillMaxWidth().height(24.dp)
    )
}

@Composable
private fun DetailToggle(label: String, checked: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = 6.dp).height(34.dp).clip(RoundedCornerShape(6.dp))
            .background(if (checked) Color(0xFFDCE8F8) else Color(0xFFEDEDED))
            .border(1.dp, if (checked) Color(0xFF3978C5) else Color(0xFFC4C4C4), RoundedCornerShape(6.dp))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) { Text("$label: ${if (checked) "On" else "Off"}", color = if (checked) Color(0xFF245C9D) else MutedText, fontSize = 13.sp) }
}

/**
 * Sample for Smudge: three vertical colour bands with a stroke dragged across them. The stroke carries the first band's
 * colour and fades out over a distance set by Strength; Edge hardness blurs it, Opacity sets its alpha and the texture
 * punches a pattern out of it.
 */
@Composable
private fun SmudgeStrokeSample(thickness: Float, opacityPct: Int, strengthPct: Int, hardness: Int, texture: SmudgeTexture, modifier: Modifier, maxFrac: Float) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val d = density
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            val red = 0xFFE8625A.toInt()
            val bands = intArrayOf(red, 0xFFF2B84B.toInt(), 0xFF4D9BD6.toInt())
            val bandPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
            bands.forEachIndexed { i, col ->
                bandPaint.color = col; bandPaint.alpha = 110
                nc.drawRect(w * i / 3f, 0f, w * (i + 1) / 3f, h, bandPaint)
            }

            val sw = (thickness * 0.22f * d).coerceIn(2f * d, h * maxFrac)
            val startX = w * 0.08f
            val reach = w * 0.84f * (0.25f + strengthPct.coerceIn(1, 100) / 100f * 0.75f)
            val smear = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeWidth = sw
                shader = android.graphics.LinearGradient(startX, 0f, startX + reach, 0f, red, red and 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP)
                alpha = opacityPct.coerceIn(1, 100) * 255 / 100
            }
            if (hardness < 100) {
                smear.maskFilter = android.graphics.BlurMaskFilter(max(2f, sw * (100 - hardness) / 100f * 0.6f), android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            val cy = h * 0.53f
            val path = android.graphics.Path().apply {
                moveTo(startX, cy + h * 0.10f)
                cubicTo(w * 0.30f, h * 0.10f, w * 0.58f, h * 0.90f, w * 0.92f, cy - h * 0.08f)
            }

            val layer = nc.saveLayer(0f, 0f, w, h, null)
            nc.drawPath(path, smear)
            if (texture != SmudgeTexture.SOLID) {
                val punch = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT)
                    color = 0xB0000000.toInt()
                    strokeWidth = max(1f, d)
                }
                val gap = 5f * d
                fun diagonals(flip: Boolean) {
                    punch.style = android.graphics.Paint.Style.STROKE
                    var x = -h
                    while (x < w + h) {
                        if (flip) nc.drawLine(x, 0f, x + h, h, punch) else nc.drawLine(x, h, x + h, 0f, punch)
                        x += gap
                    }
                }
                when (texture) {
                    SmudgeTexture.DIAGONAL -> diagonals(false)
                    SmudgeTexture.CROSSHATCH -> { diagonals(false); diagonals(true) }
                    SmudgeTexture.CANVAS -> {
                        punch.style = android.graphics.Paint.Style.STROKE
                        var x = 0f
                        while (x < w) { nc.drawLine(x, 0f, x, h, punch); x += gap }
                        var y = 0f
                        while (y < h) { nc.drawLine(0f, y, w, y, punch); y += gap }
                    }
                    SmudgeTexture.DOTS -> {
                        punch.style = android.graphics.Paint.Style.FILL
                        var y = gap / 2f
                        while (y < h) {
                            var x = gap / 2f
                            while (x < w) { nc.drawCircle(x, y, 1.3f * d, punch); x += gap }
                            y += gap
                        }
                    }
                    SmudgeTexture.GRAIN -> {
                        punch.style = android.graphics.Paint.Style.FILL
                        var seed = 12345
                        val count = (w * h / (gap * gap) * 2.2f).toInt()
                        repeat(count) {
                            seed = seed * 1103515245 + 12345
                            val rx = ((seed ushr 8) and 0xFFFF) / 65535f
                            seed = seed * 1103515245 + 12345
                            val ry = ((seed ushr 8) and 0xFFFF) / 65535f
                            nc.drawCircle(rx * w, ry * h, 0.9f * d, punch)
                        }
                    }
                    else -> Unit
                }
            }
            nc.restoreToCount(layer)
        }
    }
}


// ───────────────────────────────────────────────────── Blur selector ─────────────────────────────────────────────────────────
// Same family as the Eraser selector: preview card, blur type list (Round/Square x Hard/Soft) with ">" detail page, pinned sliders.

/** Blur (Soften) settings that live outside the shared size/opacity callbacks. Implemented by MainActivity (writes to the canvas). */
interface BlurAccess {
    var strength: Int     // 1..100
    var hardness: Int     // 0..100 (100 = hard edge)
    var shape: String     // "Round" | "Square"
    var blurAmount: Int   // 1..100
    var startBlur: Int    // 0..100
    var middleBlur: Int   // 0..100
    var endBlur: Int      // 0..100
    var jitter: Int       // 0..100
    var texture: SmudgeTexture
    var textureOpacity: Int      // 0..100
    var textureScale: Int        // 10..400
    var textureAngle: Int        // 0..359
    var textureMovement: Boolean
    var textureAntialias: Boolean
    var textureInverted: Boolean
    var pressureSensitivity: Int // 0..100
    var speedSensitivity: Int    // 0..100
}

private data class BlurType(val label: String, val shape: String, val hardness: Int)

private val BlurTypes = listOf(
    BlurType("Blur (Hard)", "Round", 100),
    BlurType("Blur (Soft)", "Round", 25),
    BlurType("Square (Hard)", "Square", 100),
    BlurType("Square (Soft)", "Square", 25)
)

@Composable
internal fun BlurSelectorPanel(vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    val access = cb.blurAccess ?: return
    var size by remember { mutableFloatStateOf(cb.getToolSize() ?: 36f) }
    var opacity by remember { mutableFloatStateOf((cb.getToolOpacity() ?: 100).toFloat()) }
    var strength by remember { mutableFloatStateOf(access.strength.toFloat()) }
    var hardness by remember { mutableFloatStateOf(access.hardness.toFloat()) }
    var shape by remember { mutableStateOf(access.shape) }
    var amount by remember { mutableFloatStateOf(access.blurAmount.toFloat()) }
    var start by remember { mutableFloatStateOf(access.startBlur.toFloat()) }
    var middle by remember { mutableFloatStateOf(access.middleBlur.toFloat()) }
    var end by remember { mutableFloatStateOf(access.endBlur.toFloat()) }
    var jitter by remember { mutableFloatStateOf(access.jitter.toFloat()) }
    var texture by remember { mutableStateOf(access.texture) }
    var textureOpacity by remember { mutableFloatStateOf(access.textureOpacity.toFloat()) }
    var textureScale by remember { mutableFloatStateOf(access.textureScale.toFloat()) }
    var textureAngle by remember { mutableFloatStateOf(access.textureAngle.toFloat()) }
    var pressure by remember { mutableFloatStateOf(access.pressureSensitivity.toFloat()) }
    var speed by remember { mutableFloatStateOf(access.speedSensitivity.toFloat()) }
    var movement by remember { mutableStateOf(access.textureMovement) }
    var antialias by remember { mutableStateOf(access.textureAntialias) }
    var inverted by remember { mutableStateOf(access.textureInverted) }
    var settingsOpen by remember { mutableStateOf(false) }
    val maxSize = cb.getToolSizeMax()
    val square = shape.equals("Square", ignoreCase = true)
    val currentLabel = BlurTypes.firstOrNull { it.shape.equals(shape, true) && ((it.hardness >= 60) == (hardness >= 60f)) }?.label ?: "Blur"

    fun pick(t: BlurType) {
        shape = t.shape; hardness = t.hardness.toFloat()
        access.shape = t.shape; access.hardness = t.hardness
    }

    if (settingsOpen) {
        SettingsShell(
            title = "Blur settings", modifier = modifier, onDone = { settingsOpen = false },
            preview = {
                BlurStrokeSample(size, opacity.toInt(), amount.toInt(), hardness.toInt(), square, Modifier.matchParentSize().padding(bottom = 14.dp), 0.5f)
                Text(currentLabel, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp), color = Color.Black, fontSize = 16.sp, maxLines = 1)
            }
        ) {
            DetailValueSlider("Edge hardness", hardness, 0f..100f, "%") { hardness = it; access.hardness = it.toInt() }
            DetailValueSlider("Blur amount", amount, 1f..100f, "%") { amount = it; access.blurAmount = it.toInt() }

            DetailSectionTitle("Blur along the stroke")
            DetailValueSlider("Start blur", start, 0f..100f, "%") { start = it; access.startBlur = it.toInt() }
            DetailValueSlider("Middle blur", middle, 0f..100f, "%") { middle = it; access.middleBlur = it.toInt() }
            DetailValueSlider("End blur", end, 0f..100f, "%") { end = it; access.endBlur = it.toInt() }
            DetailValueSlider("Jitter blurring", jitter, 0f..100f, "%") { jitter = it; access.jitter = it.toInt() }

            DetailSectionTitle("Tip shape")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Round", "Square").forEach { option ->
                    DetailChip(option, shape.equals(option, true), Modifier.weight(1f)) { shape = option; access.shape = option }
                }
            }

            DetailSectionTitle("Texture")
            SmudgeTexture.values().toList().chunked(3).forEach { rowItems ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowItems.forEach { t ->
                        DetailChip(t.name.lowercase().replaceFirstChar { it.uppercase() }, texture == t, Modifier.weight(1f)) { texture = t; access.texture = t }
                    }
                }
            }
            DetailValueSlider("Texture opacity", textureOpacity, 0f..100f, "%") { textureOpacity = it; access.textureOpacity = it.toInt() }
            DetailValueSlider("Texture scale", textureScale, 10f..400f, "%") { textureScale = it; access.textureScale = it.toInt() }
            DetailValueSlider("Texture angle", textureAngle, 0f..359f, "°") { textureAngle = it; access.textureAngle = it.toInt() }
            DetailToggle("Texture follows brush", movement) { movement = !movement; access.textureMovement = movement }
            DetailToggle("Texture antialiasing", antialias) { antialias = !antialias; access.textureAntialias = antialias }
            DetailToggle("Invert texture", inverted) { inverted = !inverted; access.textureInverted = inverted }

            DetailSectionTitle("Dynamics")
            DetailValueSlider("Pressure sensitivity", pressure, 0f..100f, "%") { pressure = it; access.pressureSensitivity = it.toInt() }
            DetailValueSlider("Speed sensitivity", speed, 0f..100f, "%") { speed = it; access.speedSensitivity = it.toInt() }
            Spacer(Modifier.height(6.dp))
        }
    } else {
        Column(modifier.clip(RoundedCornerShape(12.dp)).background(PanelGray).padding(horizontal = 10.dp, vertical = 8.dp)) {
            PanelHeader("Blur", onGear = { settingsOpen = true }, onDone = { vm.closePopover() })
            PreviewCard {
                BlurStrokeSample(size, opacity.toInt(), amount.toInt(), hardness.toInt(), square, Modifier.matchParentSize().padding(bottom = 14.dp), 0.5f)
                Text(currentLabel, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 4.dp), color = Color.Black, fontSize = 16.sp, maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))

            // Blur type list
            Box(Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(6.dp)).background(Color.White)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    BlurTypes.forEach { t ->
                        val selected = t.label == currentLabel
                        Column(Modifier.fillMaxWidth()) {
                            Box(
                                Modifier.fillMaxWidth().height(50.dp).background(if (selected) RowSelected else Color.White)
                                    .clickable { pick(t) }.padding(start = 8.dp, end = 6.dp)
                            ) {
                                BlurStrokeSample(
                                    if (selected) size else 36f, 100, if (selected) amount.toInt() else 60, t.hardness, t.shape.equals("Square", true),
                                    Modifier.fillMaxSize().padding(bottom = 8.dp), 0.34f
                                )
                                Text(t.label, Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp), color = InkText, fontSize = 13.sp, maxLines = 1)
                                if (selected) Text(formatSize(size), Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = 6.dp), color = MutedText, fontSize = 12.sp)
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(RowDivider))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            PinnedThreeControls(
                size, maxSize, strength, opacity,
                onSize = { size = it; cb.setToolSize(it) },
                onStrength = { strength = it; access.strength = it.toInt() },
                onOpacity = { opacity = it; cb.setToolOpacity(it.toInt()) }
            )
        }
    }
}

/**
 * Sample for Blur: sharp dark/light bars with a stroke across them whose colours are pulled toward the average grey as
 * Blur amount rises, so the crossing reads as softened. Edge hardness blurs the stroke rim; Square gives blunt ends.
 */
@Composable
private fun BlurStrokeSample(thickness: Float, opacityPct: Int, blurDegree: Int, hardness: Int, square: Boolean, modifier: Modifier, maxFrac: Float) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val d = density
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            val dark = 58
            val light = 237
            val barPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
            for (i in 0 until 4) {
                val g = if (i % 2 == 0) dark else light
                barPaint.color = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                nc.drawRect(w * i / 4f, 0f, w * (i + 1) / 4f, h, barPaint)
            }

            val f = 0.30f + 0.65f * blurDegree.coerceIn(1, 100) / 100f
            fun softGray(v: Int): Int {
                val g = (v + (147 - v) * f).toInt().coerceIn(0, 255)
                return (0xFF shl 24) or (g shl 16) or (g shl 8) or g
            }
            val sw = (thickness * 0.22f * d).coerceIn(2f * d, h * maxFrac)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = if (square) android.graphics.Paint.Cap.SQUARE else android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeWidth = sw
                shader = android.graphics.LinearGradient(
                    0f, 0f, w, 0f,
                    intArrayOf(softGray(dark), softGray(light), softGray(dark), softGray(light)),
                    floatArrayOf(0.125f, 0.375f, 0.625f, 0.875f),
                    android.graphics.Shader.TileMode.CLAMP
                )
                alpha = opacityPct.coerceIn(1, 100) * 255 / 100
            }
            if (hardness < 100) {
                paint.maskFilter = android.graphics.BlurMaskFilter(max(2f, sw * (100 - hardness) / 100f * 0.6f), android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            val cy = h * 0.53f
            val path = android.graphics.Path().apply {
                moveTo(w * 0.08f, cy + h * 0.12f)
                cubicTo(w * 0.30f, h * 0.04f, w * 0.58f, h * 0.94f, w * 0.92f, cy - h * 0.10f)
            }
            nc.drawPath(path, paint)
        }
    }
}
