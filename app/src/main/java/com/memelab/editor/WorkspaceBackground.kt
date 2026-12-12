package com.memelab.editor

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Workspace (viewport) background: the area AROUND the artboard.
 *
 * It is pure UI chrome. It is never written into a layer, the project file or an export.
 * Canvas paper is a separate artboard surface; only that selected paper plus artwork is exported.
 */
object WorkspacePresets {
    const val DEFAULT: Int = 0xFFBFBFBF.toInt()  // ibis-style flat mid-gray: white paper stands out, chrome blends in
    /** name, ARGB — exactly the artist presets requested. */
    val all: List<Pair<String, Int>> = listOf(
        "Classic ibis Gray" to 0xFFBFBFBF.toInt(),
        "True Neutral Mid-Gray" to 0xFF808080.toInt(),
        "Soft Slate Dark" to 0xFF1F2123.toInt(),
        "OLED Pitch Black" to 0xFF000000.toInt(),
        "Warm Desk / Studio" to 0xFF2B2825.toInt(),
        "Light Paper / Studio" to 0xFFE5E5E5.toInt(),
        "Muted Sage / Olive" to 0xFF2A302C.toInt()
    )

    fun hex(argb: Int): String = String.format(java.util.Locale.US, "#%06X", argb and 0xFFFFFF)

    /** Accepts "RRGGBB", "#RRGGBB" (and 3-digit "RGB"); returns an opaque ARGB int or null. */
    fun parseHex(text: String): Int? {
        var t = text.trim().removePrefix("#")
        if (t.length == 3) t = t.map { "$it$it" }.joinToString("")
        if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        return (0xFF000000 or t.toLong(16)).toInt()
    }
}

/** Persistence for the workspace color (SharedPreferences, survives app restarts). */
class WorkspaceBackgroundStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ava_ui_v1", Context.MODE_PRIVATE)
    fun load(defaultColor: Int = WorkspacePresets.DEFAULT): Int = prefs.getInt(KEY, defaultColor) or 0xFF000000.toInt() // always opaque
    fun save(argb: Int) { prefs.edit().putInt(KEY, argb or 0xFF000000.toInt()).apply() }
    fun hasSavedColor(): Boolean = prefs.contains(KEY)
    private companion object { const val KEY = "workspace_bg_color" }
}

/**
 * Preset swatches + Custom color (hex field and the existing hue/saturation wheel).
 * Stateless apart from the "custom picker open" toggle: the caller owns [current] and persists in [onPick],
 * so changing it never touches the active tool, brush or layers.
 */
@Composable
fun WorkspaceBackgroundSelector(current: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val ink = theme.colors.textPrimary
    val accent = theme.colors.accent
    val isPreset = WorkspacePresets.all.any { it.second == current }
    var customOpen by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Workspace Background", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        // 6 presets, 3 per row so they stay finger-sized in a narrow popover
        WorkspacePresets.all.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (name, argb) ->
                    val selected = argb == current
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth().height(if (matte) 48.dp else 44.dp).clip(RoundedCornerShape(if (matte) theme.shapes.control else 10.dp)).background(Color(argb))
                                .border(if (selected) BorderStroke(3.dp, accent) else BorderStroke(1.dp, if (matte) theme.colors.hairline else Color(0x99FFFFFF)), RoundedCornerShape(if (matte) theme.shapes.control else 10.dp))
                                .semantics { contentDescription = "$name ${WorkspacePresets.hex(argb)}" }
                                .clickable { onPick(argb) }
                        )
                        Text(WorkspacePresets.hex(argb), color = ink, fontSize = if (matte) 12.sp else 10.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        // Custom button: shows the current color when it is not a preset
        Row(
            Modifier.fillMaxWidth().height(if (matte) 48.dp else 44.dp).clip(RoundedCornerShape(if (matte) theme.shapes.control else 10.dp))
                .background(if (matte) theme.colors.raised else Color(0x33FFFFFF))
                .border(BorderStroke(if (!isPreset) 2.dp else 1.dp, if (!isPreset) accent else if (matte) theme.colors.hairline else Color(0x99FFFFFF)), RoundedCornerShape(if (matte) theme.shapes.control else 10.dp))
                .clickable { customOpen = !customOpen }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).border(1.dp, Color(0x99FFFFFF), CircleShape).then(
                    if (!isPreset) Modifier.background(Color(current))
                    else Modifier.background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                )
            )
            Text("Custom Color…", Modifier.weight(1f).padding(start = 10.dp), color = ink, fontSize = 14.sp)
            if (!isPreset) Text(WorkspacePresets.hex(current), color = ink, fontSize = 12.sp)
            Text(if (customOpen) "▴" else "▾", color = ink, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
        }
        if (customOpen) CustomWorkspaceColorPicker(current, onPick)
    }
}

@Composable
private fun CustomWorkspaceColorPicker(current: Int, onPick: (Int) -> Unit) {
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val ink = theme.colors.textPrimary
    var hexText by remember { mutableStateOf(WorkspacePresets.hex(current)) }
    var hexError by remember { mutableStateOf(false) }
    // Keep the field in sync when the color changes from the wheel or a preset.
    LaunchedEffect(current) { if (WorkspacePresets.parseHex(hexText) != current) { hexText = WorkspacePresets.hex(current); hexError = false } }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AndroidView(
            factory = { ctx -> ColorWheelView(ctx, current) { argb -> onPick(argb or 0xFF000000.toInt()) } },
            update = { view -> if ((view.selectedColor and 0xFFFFFF) != (current and 0xFFFFFF)) view.setColor(current) },
            modifier = Modifier.fillMaxWidth().height(210.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hex", color = ink, fontSize = 13.sp)
            BasicTextField(
                value = hexText,
                onValueChange = { text ->
                    hexText = text.take(7)
                    val parsed = WorkspacePresets.parseHex(hexText)
                    hexError = parsed == null
                    if (parsed != null) onPick(parsed) // live preview as soon as the hex is valid
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                textStyle = TextStyle(color = ink, fontSize = 15.sp),
                cursorBrush = SolidColor(theme.colors.accent),
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(if (matte) theme.shapes.control else 8.dp)).background(if (matte) theme.colors.workspace else Color(0x55000000))
                    .border(1.dp, if (hexError) Color(0xFFFF6B6B) else if (matte) theme.colors.hairline else Color(0x66FFFFFF), RoundedCornerShape(if (matte) theme.shapes.control else 8.dp)).padding(horizontal = 10.dp, vertical = 9.dp)
            )
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).background(Color(current)).border(1.dp, Color(0x99FFFFFF), RoundedCornerShape(6.dp)))
        }
        Text("Only changes the area around the canvas. Never exported.", color = theme.colors.textSecondary, fontSize = if (matte) 12.sp else 11.sp)
    }
}
