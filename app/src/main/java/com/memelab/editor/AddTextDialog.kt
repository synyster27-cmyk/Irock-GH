package com.memelab.editor

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.memelab.editor.ui.theme.*

/** Everything the canvas needs to create a text layer (maps 1:1 onto MemeCanvasView.addTextLayer). */
data class TextLayerSpec(
    val text: String,
    val color: Int,
    val sizePx: Float,
    val fontFamily: String,
    val bold: Boolean,
    val italic: Boolean,
    val align: Int,            // 0 left, 1 center, 2 right
    val outline: Boolean,
    val outlineColor: Int,
    val outlineWidth: Float,
    val shadow: Boolean,
    val lineSpacing: Float
)

private val TextFonts = listOf("Sans" to "sans-serif", "Serif" to "serif", "Mono" to "monospace", "Casual" to "casual", "Script" to "cursive")
private val TextSwatches = listOf(0xFFFFFFFF, 0xFF000000, 0xFFE53935, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFFD81B60).map { it.toInt() }

/**
 * Modern replacement for the stock "Add text layer" AlertDialog: live preview that uses the exact same
 * paint settings as the final layer, font / style / alignment / size / color / outline / shadow controls.
 */
@Composable
fun AddTextDialog(
    brushColor: Int,
    referenceWidthPx: Int,
    onDismiss: () -> Unit,
    onAdd: (TextLayerSpec) -> Unit
) {
    val theme = AppUiThemePalette.activeTheme
    val accent = Color(0xFF2F80ED)
    val panelWhite = Color(0xFFFDFDFD)
    val ink = Color(0xFF4B4F54)
    val muted = Color(0xFF858B91)
    val line = Color(0xFFE1E5E9)
    val tile = Color(0xFFF3F5F7)

    var text by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(brushColor or 0xFF000000.toInt()) }
    var textSize by remember { mutableFloatStateOf(72f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var font by remember { mutableStateOf("sans-serif") }
    var fontWeight by remember { mutableStateOf("Light") }
    var bold by remember { mutableStateOf(false) }
    var italic by remember { mutableStateOf(false) }
    var align by remember { mutableIntStateOf(1) }
    var outline by remember { mutableStateOf(false) }
    var shadow by remember { mutableStateOf(true) }
    var lineSpacing by remember { mutableFloatStateOf(1.2f) }
    var outlineW by remember { mutableFloatStateOf(6f) }
    var advanced by remember { mutableStateOf(false) }
    var colorMenu by remember { mutableStateOf(false) }
    var fontMenu by remember { mutableStateOf(false) }
    var weightMenu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val valid = text.isNotBlank()
    val outlineColor = if (Color(color).luminance01() > 0.5f) Color.Black.toArgb() else Color.White.toArgb()
    val outlineWidth = outlineW.coerceIn(1f, 32f)
    val fontNames = listOf("Roboto" to "sans-serif", "Serif" to "serif", "Mono" to "monospace", "Casual" to "casual", "Script" to "cursive")
    val swatches = (listOf(brushColor or 0xFF000000.toInt()) + TextSwatches).distinct()
    val none = remember { MutableInteractionSource() }

    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).imePadding()
            .clickable(indication = null, interactionSource = none) { if (!valid) onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).widthIn(max = 560.dp).fillMaxWidth()
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {},
            color = panelWhite,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFFE7E9EC)),
            shadowElevation = 16.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                    .heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Close control, aligned like the compact floating editor in the reference.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(Modifier.size(26.dp).clip(CircleShape).clickable { onDismiss() }, contentAlignment = Alignment.Center) {
                        Text("×", color = Color(0xFF6C9BCB), fontSize = 25.sp, fontWeight = FontWeight.Normal)
                    }
                }

                // Main editable text box occupies the dominant upper area of the panel.
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 92.dp, max = 142.dp)
                        .clip(RoundedCornerShape(9.dp)).background(Color.White)
                        .border(1.dp, Color(0xFFDDE2E6), RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.TopStart
                ) {
                    if (text.isEmpty()) Text("Enter text…", color = Color(0xFFB0B5BA), fontSize = 15.sp)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it.take(500) },
                        textStyle = TextStyle(
                            color = Color(color).copy(alpha = opacity),
                            fontSize = 16.sp,
                            fontWeight = if (bold) FontWeight.Bold else FontWeight.Light,
                            fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal
                        ),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                }

                // Font family, face, color, emphasis and paragraph alignment share one compact toolbar row.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1.25f)) {
                        CompactTextChoice(fontNames.firstOrNull { it.second == font }?.first ?: "Roboto", ink, line) { fontMenu = true }
                        androidx.compose.material3.DropdownMenu(
                            expanded = fontMenu,
                            onDismissRequest = { fontMenu = false },
                            properties = PopupProperties(focusable = false)
                        ) {
                            fontNames.forEach { (name, family) ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(name) }, onClick = { font = family; fontMenu = false })
                            }
                        }
                    }
                    Box(Modifier.weight(1.15f)) {
                        CompactTextChoice(fontWeight, ink, line) { weightMenu = true }
                        androidx.compose.material3.DropdownMenu(
                            expanded = weightMenu,
                            onDismissRequest = { weightMenu = false },
                            properties = PopupProperties(focusable = false)
                        ) {
                            listOf("Light", "Regular", "Bold").forEach { value ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(value) }, onClick = {
                                    fontWeight = value; bold = value == "Bold"; weightMenu = false
                                })
                            }
                        }
                    }
                    Box {
                        Box(Modifier.size(38.dp).clip(RoundedCornerShape(7.dp)).border(1.dp, Color(0xFF9DA3A9), RoundedCornerShape(7.dp)).clickable { colorMenu = true }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(21.dp).background(Color(color), RoundedCornerShape(2.dp)).border(1.dp, Color(0xFF777777), RoundedCornerShape(2.dp)))
                        }
                        androidx.compose.material3.DropdownMenu(expanded = colorMenu, onDismissRequest = { colorMenu = false }) {
                            Column(Modifier.width(190.dp).padding(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                swatches.chunked(5).forEach { group ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        group.forEach { swatch ->
                                            Box(Modifier.size(25.dp).clip(CircleShape).background(Color(swatch))
                                                .border(if (color == swatch) 2.dp else 1.dp, if (color == swatch) accent else Color.LightGray, CircleShape)
                                                .clickable { color = swatch; colorMenu = false })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    SmallTextToggle("B", bold, accent, tile, Modifier.size(36.dp)) { bold = !bold; fontWeight = if (bold) "Bold" else "Light" }
                    SmallTextToggle("I", italic, accent, tile, Modifier.size(36.dp), italic = true) { italic = !italic }
                    SmallTextToggle("E", outline, accent, tile, Modifier.size(36.dp)) { outline = !outline }
                    (0..2).forEach { a ->
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(7.dp)).background(if (align == a) accent else tile)
                            .clickable { align = a }, contentAlignment = Alignment.Center) {
                            AlignGlyph(a, if (align == a) Color.White else Color(0xFF9AA2AA))
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Opacity:", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    StudioTextSlider(opacity, { opacity = it }, 0f..1f, accent, Color(0xFFE1E5E9), Color.White, "Text opacity", Modifier.weight(1f))
                    Text("${(opacity * 100).toInt()}%", color = muted, fontSize = 10.sp)
                    Text("Font size:", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    StudioTextSlider(textSize, { textSize = it }, 16f..300f, accent, Color(0xFFE1E5E9), Color.White, "Font size", Modifier.weight(1f))
                    Text("${textSize.toInt()}", color = muted, fontSize = 10.sp)
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Shadow:", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(20.dp).clip(CircleShape).background(if (shadow) Color(0xFF806B43) else Color(0xFFE5E8EB))
                        .clickable { shadow = !shadow }, contentAlignment = Alignment.Center) {
                        Text(if (shadow) "✓" else "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(7.dp)).clickable { advanced = !advanced }, contentAlignment = Alignment.Center) {
                        Text(if (advanced) "⌃" else "›", color = Color(0xFF6C9BCB), fontSize = 24.sp)
                    }
                }

                if (advanced) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Outline width", color = ink, fontSize = 12.sp)
                        StudioTextSlider(outlineW, { outlineW = it }, 1f..32f, accent, line, Color.White, "Outline width", Modifier.weight(1f))
                        Text("${outlineW.toInt()} px", color = muted, fontSize = 10.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Line spacing", color = ink, fontSize = 12.sp)
                        StudioTextSlider(lineSpacing, { lineSpacing = it }, 0.8f..2f, accent, line, Color.White, "Line spacing", Modifier.weight(1f))
                        Text(String.format(java.util.Locale.US, "%.1f×", lineSpacing), color = muted, fontSize = 10.sp)
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(112.dp).height(38.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Color(0xFF9DA3A9), RoundedCornerShape(8.dp))
                        .clickable { text = "" }, contentAlignment = Alignment.Center) {
                        Text("Delete", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(128.dp).height(38.dp).clip(RoundedCornerShape(8.dp)).background(if (valid) Color(0xFFF39A00) else Color(0xFFF39A00).copy(alpha = 0.45f))
                        .clickable(enabled = valid) {
                            val alphaColor = (color and 0x00FFFFFF) or ((opacity * 255).toInt().coerceIn(0, 255) shl 24)
                            onAdd(TextLayerSpec(text.trimEnd(), alphaColor, textSize, font, bold, italic, align, outline, outlineColor, outlineWidth, shadow, lineSpacing))
                        }, contentAlignment = Alignment.Center) {
                        Text("Apply", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Compact, theme-aware text-control slider. Drawn locally rather than using Material Slider. */
@Composable
private fun StudioTextSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    activeColor: Color,
    inactiveColor: Color,
    thumbRing: Color,
    description: String,
    modifier: Modifier = Modifier
) {
    val current by rememberUpdatedState(value)
    val callback by rememberUpdatedState(onValueChange)
    val rangeStart = valueRange.start
    val rangeEnd = valueRange.endInclusive
    fun normalized(v: Float) = ((v - rangeStart) / (rangeEnd - rangeStart)).coerceIn(0f, 1f)
    Canvas(
        modifier.fillMaxWidth().height(30.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
            }
            .pointerInput(rangeStart, rangeEnd) {
                detectTapGestures { point ->
                    val inset = 7.dp.toPx()
                    val fraction = ((point.x - inset) / (size.width - inset * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    callback(rangeStart + fraction * (rangeEnd - rangeStart))
                }
            }
            .pointerInput(rangeStart, rangeEnd) {
                detectDragGestures(
                    onDragStart = { point ->
                        val inset = 7.dp.toPx()
                        val fraction = ((point.x - inset) / (size.width - inset * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        callback(rangeStart + fraction * (rangeEnd - rangeStart))
                    }
                ) { change, _ ->
                    change.consume()
                    val inset = 7.dp.toPx()
                    val fraction = ((change.position.x - inset) / (size.width - inset * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    callback(rangeStart + fraction * (rangeEnd - rangeStart))
                }
            }
    ) {
        val centerY = size.height / 2f
        val inset = 7.dp.toPx()
        val startX = inset
        val endX = size.width - inset
        val thumbX = startX + (endX - startX) * normalized(current)
        drawLine(inactiveColor, Offset(startX, centerY), Offset(endX, centerY), 3.dp.toPx(), StrokeCap.Round)
        drawLine(activeColor, Offset(startX, centerY), Offset(thumbX, centerY), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(thumbRing.copy(alpha = 0.95f), 7.dp.toPx(), Offset(thumbX, centerY))
        drawCircle(activeColor, 5.dp.toPx(), Offset(thumbX, centerY))
    }
}

@Composable
private fun CompactTextChoice(label: String, ink: Color, border: Color, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(7.dp)).background(Color.White)
        .border(1.dp, border, RoundedCornerShape(7.dp)).clickable(onClick = onClick).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = ink, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun SmallTextToggle(label: String, selected: Boolean, accent: Color, tile: Color, modifier: Modifier, italic: Boolean = false, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(7.dp)).background(if (selected) accent else tile)
        .border(1.dp, if (selected) accent else Color(0xFFE1E5E9), RoundedCornerShape(7.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) Color.White else Color(0xFF9AA2AA), fontSize = 15.sp,
            fontWeight = if (label == "B") FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal)
    }
}

@Composable private fun SectionLabel(label: String, color: Color, compact: Boolean = false, matte: Boolean = false) =
    Text(label, color = color, fontSize = if (matte) 12.sp else if (compact) 10.sp else 13.sp, fontWeight = FontWeight.Bold, letterSpacing = if (compact) 0.6.sp else 1.sp)

@Composable private fun Choice(label: String, selected: Boolean, accent: Color, tile: Color, modifier: Modifier, bold: Boolean = false, italic: Boolean = false, compact: Boolean = false, matte: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.height(if (compact && !matte) 30.dp else 40.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) accent.copy(alpha = 0.18f) else tile)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else AppUiThemePalette.popupBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, color = if (selected) accent else AppUiThemePalette.textPrimary, fontSize = if (compact && !matte) 10.sp else 12.sp, maxLines = 1,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            fontStyle = if (italic) androidx.compose.ui.text.font.FontStyle.Italic else null
        )
    }
}

@Composable private fun AlignGlyph(align: Int, tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width; val h = size.height
        val sw = 2.dp.toPx()
        val widths = listOf(1f, .62f, .85f, .5f)
        widths.forEachIndexed { i, f ->
            val y = h * (.18f + i * .21f)
            val len = w * f
            val x0 = when (align) { 1 -> (w - len) / 2f; 2 -> w - len; else -> 0f }
            drawLine(tint, Offset(x0, y), Offset(x0 + len, y), sw, cap = StrokeCap.Round)
        }
    }
}

private fun Color.luminance01(): Float = 0.299f * red + 0.587f * green + 0.114f * blue
