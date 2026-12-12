package com.memelab.editor

import android.app.Dialog
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** Rounded, theme-coloured dialog hosting Compose content; replaces the stock AlertDialog look. */
internal fun ComponentActivity.showSettingsDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit = {},
    showCancel: Boolean = false,
    dim: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.window?.decorView?.let {
        it.setViewTreeLifecycleOwner(this)
        it.setViewTreeSavedStateRegistryOwner(this)
    }
    dialog.setContentView(ComposeView(this).apply {
        setContent {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppUiThemePalette.popupSurface).padding(18.dp)) {
                Text(title, color = AppUiThemePalette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 8.dp), content = content)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    if (showCancel) DialogAction("Cancel", false) { dialog.dismiss() }
                    DialogAction(confirmLabel, true) { onConfirm(); dialog.dismiss() }
                }
            }
        }
    })
    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    if (!dim) dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    dialog.show()
    dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.9f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
}

@Composable
private fun DialogAction(label: String, primary: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(20.dp))
            .background(if (primary) AppUiThemePalette.activeAccent else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        color = if (primary) Color.White else AppUiThemePalette.textPrimary, fontSize = 14.sp
    )
}

@Composable
internal fun SettingsSlider(label: String, initial: Int, min: Int, max: Int, suffix: String, onChange: (Int) -> Unit) {
    var value by remember { mutableFloatStateOf(initial.coerceIn(min, max).toFloat()) }
    fun set(v: Float) {
        val next = v.coerceIn(min.toFloat(), max.toFloat())
        val changed = next.toInt() != value.toInt()
        value = next
        if (changed) onChange(next.toInt())
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(label, Modifier.weight(1f), color = AppUiThemePalette.textPrimary, fontSize = 14.sp)
        Text("${value.toInt()}$suffix", color = AppUiThemePalette.textSecondary, fontSize = 14.sp)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton(plus = false) { set(value.toInt() - 1f) }
        IbisSlider(value, min.toFloat()..max.toFloat(), { set(it) }, null, false, Modifier.weight(1f).padding(horizontal = 4.dp))
        StepButton(plus = true) { set(value.toInt() + 1f) }
    }
}

@Composable
internal fun SettingsHeading(text: String) {
    Text(text, Modifier.padding(top = 14.dp, bottom = 4.dp), color = AppUiThemePalette.textSecondary, fontSize = 13.sp)
}

@Composable
internal fun SettingsSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), color = AppUiThemePalette.textPrimary, fontSize = 14.sp)
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = AppUiThemePalette.activeAccent, checkedThumbColor = Color.White))
    }
}

/** Single-choice segmented control. */
@Composable
internal fun <T> SettingsSegments(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (option, label) ->
            val chosen = option == selected
            Box(
                Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (chosen) AppUiThemePalette.activeAccent else Color.Transparent)
                    .border(1.dp, if (chosen) AppUiThemePalette.activeAccent else AppUiThemePalette.track, RoundedCornerShape(10.dp))
                    .clickable { onPick(option) },
                contentAlignment = Alignment.Center
            ) { Text(label, color = if (chosen) Color.White else AppUiThemePalette.textPrimary, fontSize = 12.sp, maxLines = 1) }
        }
    }
}

@Composable
internal fun SettingsColorDots(colors: List<Int>, initial: Int, onPick: (Int) -> Unit) {
    var selected by remember { mutableIntStateOf(initial) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEach { color ->
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(Color(color))
                    .border(if (color == selected) 3.dp else 1.dp, if (color == selected) AppUiThemePalette.activeAccent else AppUiThemePalette.track, CircleShape)
                    .clickable { selected = color; onPick(color) }
            )
        }
    }
}
