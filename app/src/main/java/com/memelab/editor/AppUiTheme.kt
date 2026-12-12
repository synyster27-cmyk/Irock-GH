package com.memelab.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.memelab.editor.ui.theme.*

/** Persistent appearance choices. Classic tokens intentionally match the original editor values. */
object AppUiTheme {
    const val CLASSIC_IBIS = 0
    const val MATTE_STUDIO_GRAY = 1
    const val OBSIDIAN_STUDIO = 2

    val names = listOf("Classic ibis-Inspired", "Matte Studio Gray", "Obsidian Studio")
    val descriptions = listOf(
        "Keep the original Fixava interface appearance.",
        "Layered charcoal-gray surfaces, floating chrome and restrained borders.",
        "Deep graphite surfaces, quiet borders and cool studio highlights."
    )

    /** Theme resource used by standalone Android AlertDialogs outside MainActivity. */
    fun alertDialogStyle(): Int = when (AppUiThemePalette.selected) {
        MATTE_STUDIO_GRAY -> R.style.MatteIbisAlertDialog
        OBSIDIAN_STUDIO -> R.style.ObsidianIbisAlertDialog
        else -> R.style.IbisAlertDialog
    }
}

/** Compatibility shim: legacy call sites read the active AvaTheme tokens. */
object AppUiThemePalette {
    var selected by mutableIntStateOf(AppUiTheme.CLASSIC_IBIS)
    val activeTheme get() = when (selected) {
        AppUiTheme.MATTE_STUDIO_GRAY -> MatteTheme
        AppUiTheme.OBSIDIAN_STUDIO -> ObsidianTheme
        else -> ClassicTheme
    }
    val editorSurface get() = activeTheme.colors.workspace
    val toolbarSurface get() = activeTheme.colors.rail
    val popupSurface get() = activeTheme.colors.panel
    val popupBorder get() = activeTheme.colors.hairline
    val recessedSurface get() = if (selected == AppUiTheme.CLASSIC_IBIS) activeTheme.colors.raised else activeTheme.colors.workspace
    val textPrimary get() = activeTheme.colors.textPrimary
    val textSecondary get() = activeTheme.colors.textSecondary
    val icon get() = activeTheme.colors.icon
    val activeAccent get() = activeTheme.colors.accent
    val systemSurface get() = if (selected == AppUiTheme.CLASSIC_IBIS) Color(0xFF2B2B2B) else activeTheme.colors.rail
    val buttonSurface get() = activeTheme.colors.raised
    val buttonActive get() = activeTheme.colors.accentContainer
    val track get() = activeTheme.colors.track
    val thumb get() = activeTheme.colors.thumb
}

/** Optional callback for custom native views whose visual surfaces need theme-specific drawing. */
interface AppUiThemeAwareView {
    fun applyAppUiTheme(theme: Int)
}

/** Shared Android-View adapter. Registered popup roots can be recolored live and restored exactly. */
object AppUiNativeTheme {
    private data class Snapshot(
        val background: android.graphics.drawable.Drawable?,
        val backgroundTint: android.content.res.ColorStateList?,
        val textColors: android.content.res.ColorStateList?,
        val imageTint: android.content.res.ColorStateList?,
        val buttonTint: android.content.res.ColorStateList?,
        val progressTint: android.content.res.ColorStateList?,
        val progressBackgroundTint: android.content.res.ColorStateList?,
        val thumbTint: android.content.res.ColorStateList?,
        val secondaryProgressTint: android.content.res.ColorStateList?
    )

    private val roots = java.util.WeakHashMap<android.view.View, Boolean>()
    private val originals = java.util.WeakHashMap<android.view.View, Snapshot>()

    @Synchronized
    fun apply(view: android.view.View, styleRootBackground: Boolean = true): android.view.View {
        captureTree(view)
        roots[view] = styleRootBackground
        applyCurrentTheme(view, styleRootBackground)
        applyThemeAwareTree(view)
        return view
    }

    /** Call after changing AppUiThemePalette.selected to update already-open native popups too. */
    @Synchronized
    fun refreshRegistered() {
        roots.entries.toList().forEach { entry ->
            val root = entry.key
            if (root != null) {
                captureTree(root)
                applyCurrentTheme(root, entry.value)
                applyThemeAwareTree(root)
            }
        }
    }

    private fun applyThemeAwareTree(node: android.view.View) {
        (node as? AppUiThemeAwareView)?.applyAppUiTheme(AppUiThemePalette.selected)
        if (node is android.view.ViewGroup) {
            for (i in 0 until node.childCount) applyThemeAwareTree(node.getChildAt(i))
        }
    }

    private fun copyDrawable(drawable: android.graphics.drawable.Drawable?): android.graphics.drawable.Drawable? =
        drawable?.constantState?.newDrawable()?.mutate() ?: drawable

    private fun captureTree(node: android.view.View) {
        if (!originals.containsKey(node)) {
            originals[node] = Snapshot(
                copyDrawable(node.background),
                if (android.os.Build.VERSION.SDK_INT >= 21) node.backgroundTintList else null,
                (node as? android.widget.TextView)?.textColors,
                if (node is android.widget.ImageView && android.os.Build.VERSION.SDK_INT >= 21) node.imageTintList else null,
                if (node is android.widget.CompoundButton && android.os.Build.VERSION.SDK_INT >= 21) node.buttonTintList else null,
                if (node is android.widget.ProgressBar && android.os.Build.VERSION.SDK_INT >= 21) node.progressTintList else null,
                if (node is android.widget.ProgressBar && android.os.Build.VERSION.SDK_INT >= 21) node.progressBackgroundTintList else null,
                if (node is android.widget.SeekBar && android.os.Build.VERSION.SDK_INT >= 21) node.thumbTintList else null,
                if (node is android.widget.ProgressBar && android.os.Build.VERSION.SDK_INT >= 21) node.secondaryProgressTintList else null
            )
        }
        if (node is android.view.ViewGroup) for (i in 0 until node.childCount) captureTree(node.getChildAt(i))
    }

    private fun restoreTree(node: android.view.View) {
        val original = originals[node]
        if (original != null) {
            node.background = copyDrawable(original.background)
            if (android.os.Build.VERSION.SDK_INT >= 21) node.backgroundTintList = original.backgroundTint
            (node as? android.widget.TextView)?.setTextColor(original.textColors)
            if (node is android.widget.ImageView && android.os.Build.VERSION.SDK_INT >= 21) node.imageTintList = original.imageTint
            if (node is android.widget.CompoundButton && android.os.Build.VERSION.SDK_INT >= 21) node.buttonTintList = original.buttonTint
            if (node is android.widget.ProgressBar && android.os.Build.VERSION.SDK_INT >= 21) {
                node.progressTintList = original.progressTint
                node.progressBackgroundTintList = original.progressBackgroundTint
                node.secondaryProgressTintList = original.secondaryProgressTint
            }
            if (node is android.widget.SeekBar && android.os.Build.VERSION.SDK_INT >= 21) node.thumbTintList = original.thumbTint
        }
        if (node is android.view.ViewGroup) for (i in 0 until node.childCount) restoreTree(node.getChildAt(i))
    }

    private fun applyCurrentTheme(view: android.view.View, styleRootBackground: Boolean) {
        val tokens = AppUiThemePalette.activeTheme.colors
        val surface = tokens.panel.toArgb()
        val recessed = tokens.raised.toArgb()
        val ink = tokens.textPrimary.toArgb()
        val border = tokens.hairline.toArgb()
        val accent = tokens.accent.toArgb()
        fun visit(node: android.view.View) {
            if (android.os.Build.VERSION.SDK_INT >= 21 && node.isClickable && node.background != null && node !is android.widget.Button) {
                node.backgroundTintList = android.content.res.ColorStateList.valueOf(recessed)
            }
            when (node) {
                is android.widget.TextView -> {
                    val c = node.currentTextColor
                    if (c == android.graphics.Color.WHITE || c == android.graphics.Color.LTGRAY ||
                        c == android.graphics.Color.DKGRAY || c == 0xFF444444.toInt() || c == 0xFF666666.toInt()) node.setTextColor(ink)
                }
                is android.widget.SeekBar -> Unit // sliders keep their own ibisPaint-style drawables (no theme tint)
                is android.widget.CompoundButton -> if (android.os.Build.VERSION.SDK_INT >= 21) node.buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                is android.widget.Button -> {
                    node.setTextColor(ink)
                    if (android.os.Build.VERSION.SDK_INT >= 21) node.backgroundTintList = android.content.res.ColorStateList.valueOf(recessed)
                }
                is android.widget.Spinner -> if (android.os.Build.VERSION.SDK_INT >= 21) node.backgroundTintList = android.content.res.ColorStateList.valueOf(recessed)
                is ToolPaletteIconView -> node.setTintColor(tokens.icon.toArgb())
                is android.widget.ImageView -> if (android.os.Build.VERSION.SDK_INT >= 21 &&
                    (node.drawable is android.graphics.drawable.VectorDrawable || node.drawable is android.graphics.drawable.AnimatedVectorDrawable)) {
                    node.imageTintList = android.content.res.ColorStateList.valueOf(tokens.icon.toArgb())
                }
            }
            if (node is android.view.ViewGroup) for (i in 0 until node.childCount) visit(node.getChildAt(i))
        }
        val density = view.resources.displayMetrics.density
        if (styleRootBackground) {
            view.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surface)
                cornerRadius = (if (AppUiThemePalette.selected == AppUiTheme.CLASSIC_IBIS) 10f else AppUiThemePalette.activeTheme.shapes.card.value) * density
                if (AppUiThemePalette.selected != AppUiTheme.CLASSIC_IBIS) setStroke((1f * density).toInt().coerceAtLeast(1), border)
            }
        }
        visit(view)
    }
}
