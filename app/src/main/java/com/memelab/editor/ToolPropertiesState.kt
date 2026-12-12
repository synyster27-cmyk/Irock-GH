package com.memelab.editor

/** Live settings backing the bottom Tool / Brush Properties popup. */
class ToolPropertiesState {
    var isPopupOpen: Boolean = false
    var colorTolerance: Int = 40 // 0..255
    var expandShrinkPx: Int = 0 // -10..10
    var fallbackSize: Int = 36
    var fallbackStrength: Int = 60
}
