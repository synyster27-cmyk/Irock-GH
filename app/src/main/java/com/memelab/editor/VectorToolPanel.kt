package com.memelab.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Vector settings that live on the canvas. Implemented by MainActivity. */
interface VectorToolAccess {
    var penWidth: Float
    var multiSelect: Boolean
    var handleMode: String      // SMOOTH | NORMAL | ANGULAR
    var eraserMode: String      // Partial Erasing | Entire Line | Up to Intersection
    var eraserSize: Float
    fun selectAll()
    fun clearSelection()
    fun duplicate()
    fun deleteSelected()
    fun addAnchor()
    fun deleteAnchor()
    fun anchorSmooth()
    fun anchorCorner()
    fun simplify()
}

private val VPanelOuter = Color(0xFF5C5C5C)
private val VPanelRim = Color(0xFF7A7A7A)
private val VTabStrip = Color(0xFF000000)
private val VTabActive = Color(0xFF5B9BF0)
private val VSegOff = Color(0xFF3F3F3F)

private val VectorTabs = listOf(
    Triple("vector_pen", "Vector Pen", "Pen"),
    Triple("vector_select", "Select", "Select"),
    Triple("vector_vertex_edit", "Vertex Edit", "Vertex Edit"),
    Triple("vector_eraser", "Vector Eraser", "Vector Eraser")
)

/** ibisPaint-style Vector tool properties: a "Mode" row on top, a black tool strip underneath. */
@Composable
internal fun VectorToolPanel(tool: String, access: VectorToolAccess, onPickTool: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(VPanelRim).padding(3.dp).clip(RoundedCornerShape(20.dp)).background(VPanelOuter)) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tool) {
                "vector_pen" -> {
                    var width by remember { mutableFloatStateOf(access.penWidth) }
                    SliderRow("Thickness", "${width.toInt()} px", width, 2f..300f) { width = it; access.penWidth = it }
                    Text("Stroke color follows the current color.", color = Color(0xFFD0D0D0), fontSize = 12.sp)
                }
                "vector_select" -> {
                    var multi by remember { mutableStateOf(access.multiSelect) }
                    ModeRow("Mode", listOf("single", "multi"), if (multi) "multi" else "single", { multi = it == "multi"; access.multiSelect = multi }) { id, tint ->
                        if (id == "single") MonoIcon("selection", Modifier.size(22.dp), 1.8.dp, tint) else MonoIcon("layers", Modifier.size(22.dp), 1.8.dp, tint)
                    }
                    ActionRow(listOf("Select all" to access::selectAll, "Deselect" to access::clearSelection, "Duplicate" to access::duplicate, "Delete" to access::deleteSelected))
                }
                "vector_vertex_edit" -> {
                    var mode by remember { mutableStateOf(access.handleMode) }
                    TextModeRow("Handle", listOf("SMOOTH" to "Smooth", "NORMAL" to "Normal", "ANGULAR" to "Angular"), mode) { mode = it; access.handleMode = it }
                    ActionRow(listOf("Add node" to access::addAnchor, "Delete node" to access::deleteAnchor, "To smooth" to access::anchorSmooth, "To corner" to access::anchorCorner, "Simplify" to access::simplify))
                }
                "vector_eraser" -> {
                    var mode by remember { mutableStateOf(access.eraserMode) }
                    var size by remember { mutableFloatStateOf(access.eraserSize) }
                    TextModeRow("Mode", listOf("Partial Erasing" to "Partial", "Entire Line" to "Entire", "Up to Intersection" to "Intersect"), mode) { mode = it; access.eraserMode = it }
                    SliderRow("Size", "${size.toInt()} px", size, 4f..200f) { size = it; access.eraserSize = it }
                }
            }
        }
        // Black tool strip: active tool in blue, others white.
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 6.dp).clip(RoundedCornerShape(16.dp)).background(VTabStrip).padding(vertical = 8.dp)) {
            VectorTabs.forEach { (id, desc, label) ->
                val active = id == tool
                val tint = if (active) VTabActive else Color.White
                Column(
                    Modifier.weight(1f).semantics { contentDescription = desc }.clickable { if (!active) onPickTool(id) }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MonoIcon(id, Modifier.size(30.dp), 1.9.dp, tint)
                    Text(label, color = tint, fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun RowLabel(text: String) = Text(text, color = Color.White, fontSize = 20.sp)

@Composable
private fun ModeRow(label: String, ids: List<String>, selected: String, onPick: (String) -> Unit, icon: @Composable (String, Color) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { RowLabel(label) }
        Row(Modifier.clip(RoundedCornerShape(8.dp)).border(BorderStroke(2.dp, Color.White), RoundedCornerShape(8.dp))) {
            ids.forEach { id ->
                val on = id == selected
                Box(Modifier.size(width = 84.dp, height = 40.dp).background(if (on) Color.White else VSegOff).clickable { onPick(id) }, contentAlignment = Alignment.Center) {
                    icon(id, if (on) Color.Black else Color.White)
                }
            }
        }
    }
}

@Composable
private fun TextModeRow(label: String, options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { RowLabel(label) }
        Row(Modifier.clip(RoundedCornerShape(8.dp)).border(BorderStroke(2.dp, Color.White), RoundedCornerShape(8.dp))) {
            options.forEach { (value, text) ->
                val on = value.equals(selected, ignoreCase = true)
                Box(Modifier.height(40.dp).widthIn(min = 72.dp).background(if (on) Color.White else VSegOff).clickable { onPick(value) }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text(text, color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { RowLabel(label) }
            Text(value, color = Color.White, fontSize = 16.sp)
        }
        IbisSlider(current, range, onChange)
    }
}

/**
 * Same look as IbisSliderView used by the other tool panels: thick rounded grey track, blue fill,
 * big round white thumb. Sizes are authored on a 720 px wide reference screen and scaled to the device.
 */
@Composable
private fun IbisSlider(current: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val k = LocalConfiguration.current.screenWidthDp / 720f
    val thumbR = 22f * k   // dp
    val half = 7f * k      // dp, half of track thickness
    val latest by rememberUpdatedState(onChange)
    Canvas(
        Modifier.fillMaxWidth().height((thumbR * 2 + 10f * k).dp).pointerInput(range) {
            val r = thumbR.dp.toPx()
            fun valueAt(x: Float): Float {
                val left = r; val right = size.width - r
                val f = if (right > left) ((x - left) / (right - left)).coerceIn(0f, 1f) else 0f
                return Math.round(range.start + f * (range.endInclusive - range.start)).toFloat()
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                latest(valueAt(down.position.x))
                drag(down.id) { change -> latest(valueAt(change.position.x)); change.consume() }
            }
        }
    ) {
        val r = thumbR.dp.toPx(); val h = half.dp.toPx(); val cy = size.height / 2f
        val left = r; val right = size.width - r
        val span = (range.endInclusive - range.start).coerceAtLeast(1e-6f)
        val f = ((current - range.start) / span).coerceIn(0f, 1f)
        val tx = left + (right - left) * f
        drawRoundRect(Color(0xFFA6A6A6), Offset(left, cy - h), Size(right - left, h * 2), CornerRadius(h, h))
        drawRoundRect(Color(0xFF396AAC), Offset(left, cy - h), Size((tx - left).coerceAtLeast(0f), h * 2), CornerRadius(h, h))
        drawCircle(Color.White, r, Offset(tx, cy))
    }
}

@Composable
private fun ActionRow(actions: List<Pair<String, () -> Unit>>) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { (text, run) ->
            Box(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(VSegOff).clickable { run() }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text(text, color = Color.White, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}
