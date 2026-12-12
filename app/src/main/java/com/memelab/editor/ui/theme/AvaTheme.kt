package com.memelab.editor.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One source of truth for editor chrome. Canvas pixels and project content never read these tokens. */
data class AvaColors(
    val workspace: Color, val rail: Color, val panel: Color, val raised: Color,
    val hairline: Color, val hairlineStrong: Color, val accent: Color, val accentContainer: Color,
    val textPrimary: Color, val textSecondary: Color, val icon: Color, val track: Color, val thumb: Color
)
data class AvaShapes(val pill: Dp, val control: Dp, val card: Dp, val sheet: Dp)
data class AvaMetrics(val chromeInset: Dp, val railHeight: Dp, val minTouch: Dp, val elevation: Dp)
data class AvaType(val title: TextUnit, val label: TextUnit, val caption: TextUnit)
data class AvaTheme(val name: String, val colors: AvaColors, val shapes: AvaShapes, val metrics: AvaMetrics, val type: AvaType, val matteLayout: Boolean)

val ClassicTheme = AvaTheme(
    "Classic ibis-Inspired",
    AvaColors(Color(0xFFBFBFBF), Color(0xFF656565), Color(0xE633383F), Color(0xFF9A9A9A), Color(0x667F8997), Color(0x997F8997), Color(0xFF3F6FB5), Color(0xD96E6E6E), Color.White, Color(0xFFCCCCCC), Color.White, Color(0xFFA8A8A8), Color.White),
    AvaShapes(50.dp, 8.dp, 18.dp, 16.dp), AvaMetrics(0.dp, 48.dp, 48.dp, 12.dp), AvaType(18.sp, 14.sp, 11.sp), false
)
val MatteTheme = AvaTheme(
    "Matte Studio Gray",
    AvaColors(Color(0xFF292D33), Color(0xFF34383F), Color(0xFF3D424A), Color(0xFF505762), Color(0x667F8997), Color(0x997F8997), Color(0xFF83A9D8), Color(0xFF65758A), Color(0xFFF0F3F7), Color(0xFFB8C0CB), Color(0xFFE4EAF2), Color(0xFF69727F), Color(0xFFF0F3F7)),
    AvaShapes(28.dp, 12.dp, 16.dp, 22.dp), AvaMetrics(10.dp, 62.dp, 48.dp, 0.dp), AvaType(20.sp, 14.sp, 12.sp), true
)
val ObsidianTheme = AvaTheme(
    "Obsidian Studio",
    AvaColors(Color(0xFF171A1F), Color(0xFF1D2229), Color(0xFF242A32), Color(0xFF303945), Color(0xFF3D4652), Color(0xFF566477), Color(0xFFB5D2F5), Color(0xFF3B4B60), Color(0xFFF0F3F7), Color(0xFFAAB5C3), Color(0xFFE4EAF2), Color(0xFF566477), Color(0xFFF0F3F7)),
    AvaShapes(30.dp, 13.dp, 18.dp, 24.dp), AvaMetrics(12.dp, 64.dp, 48.dp, 0.dp), AvaType(21.sp, 14.sp, 12.sp), true
)

val LocalAvaTheme = staticCompositionLocalOf { ClassicTheme }
@Composable fun ProvideAvaTheme(theme: AvaTheme, content: @Composable () -> Unit) = CompositionLocalProvider(LocalAvaTheme provides theme, content = content)

@Composable fun AvaSurface(tier: Int, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = LocalAvaTheme.current
    val color = when (tier.coerceIn(0, 3)) { 0 -> t.colors.workspace; 1 -> t.colors.rail; 2 -> t.colors.panel; else -> t.colors.raised }
    Box(modifier.shadow(t.metrics.elevation, RoundedCornerShape(t.shapes.card)).clip(RoundedCornerShape(t.shapes.card)).background(color).then(if (t.matteLayout) Modifier.border(1.dp, t.colors.hairline, RoundedCornerShape(t.shapes.card)) else Modifier), content = content)
}
@Composable fun AvaPill(modifier: Modifier = Modifier, selected: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val t = LocalAvaTheme.current
    val shape = RoundedCornerShape(t.shapes.pill)
    var m = modifier.clip(shape).background(if (selected) t.colors.accentContainer else t.colors.raised)
    if (t.matteLayout) m = m.border(1.dp, if (selected) t.colors.accent else t.colors.hairline, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Box(m, contentAlignment = Alignment.Center, content = content)
}
@Composable fun AvaIconButton(selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val t = LocalAvaTheme.current
    val shape = RoundedCornerShape(t.shapes.pill)
    Box(modifier.size(t.metrics.minTouch).clip(shape).background(if (selected) t.colors.accentContainer else Color.Transparent)
        .then(if (t.matteLayout) Modifier.border(1.dp, if (selected) t.colors.accent.copy(alpha = 0.8f) else Color.Transparent, shape) else Modifier)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        content()
        if (selected && t.matteLayout) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(width = 12.dp, height = 3.dp).background(t.colors.accent, CircleShape))
    }
}
@Composable fun AvaHairline(modifier: Modifier = Modifier, strong: Boolean = false) { val c = LocalAvaTheme.current.colors; Box(modifier.height(1.dp).background(if (strong) c.hairlineStrong else c.hairline)) }
@Composable fun AvaField(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) { val t = LocalAvaTheme.current; Box(modifier.clip(RoundedCornerShape(t.shapes.control)).background(t.colors.workspace).border(1.dp, t.colors.hairline, RoundedCornerShape(t.shapes.control)).padding(horizontal = 12.dp, vertical = 10.dp), content = content) }
enum class AvaButtonStyle { Primary, Secondary, Ghost }
@Composable fun AvaButton(label: String, style: AvaButtonStyle, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = LocalAvaTheme.current
    val bg = when (style) { AvaButtonStyle.Primary -> t.colors.accentContainer; AvaButtonStyle.Secondary -> t.colors.raised; AvaButtonStyle.Ghost -> Color.Transparent }
    val fg = t.colors.textPrimary
    Surface(modifier = modifier.heightIn(min = t.metrics.minTouch).clip(RoundedCornerShape(t.shapes.control)).clickable(onClick = onClick), color = bg, shape = RoundedCornerShape(t.shapes.control), border = if (style == AvaButtonStyle.Ghost) null else androidx.compose.foundation.BorderStroke(1.dp, t.colors.hairline), shadowElevation = t.metrics.elevation) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Text(label, color = fg, fontSize = t.type.label, fontWeight = FontWeight.SemiBold) }
    }
}
@Composable fun AvaSheet(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalAvaTheme.current
    Surface(modifier, color = t.colors.panel, shape = RoundedCornerShape(t.shapes.sheet), border = if (t.matteLayout) androidx.compose.foundation.BorderStroke(1.dp, t.colors.hairline) else null, shadowElevation = t.metrics.elevation) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}
