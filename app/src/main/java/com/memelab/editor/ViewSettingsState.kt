package com.memelab.editor

import android.graphics.Color

/** Central state for non-destructive canvas display options. */
class ViewSettingsState {
    data class GridConfig(var spacingPx: Int = 32, var color: Int = Color.GRAY, var opacity: Int = 55)
    var isReferenceWindowOpen: Boolean = false
    var isGridVisible: Boolean = false
    val gridConfig = GridConfig()
    var zoomInterpolation: Boolean = true
    var displayWhenZoomed: DisplayWhenZoomed = DisplayWhenZoomed.NONE
    enum class DisplayWhenZoomed { NONE, GRID, DOT }
}
