package com.memelab.editor

/** Configuration for automatic recognition while drawing a shape. */
data class SmartShapeConfig(
    var holdDelayMs: Int = 350,
    var recognizeLine: Boolean = true,
    var recognizeCircleEllipse: Boolean = true,
    var recognizeTriangle: Boolean = true,
    var recognizeRectanglePolygon: Boolean = true
) {
    fun copySafe() = copy(holdDelayMs = holdDelayMs.coerceIn(100, 1500))
}

/** UI-facing state for the top-toolbar Shape Tool and its popover. */
class ShapeToolState {
    companion object {
        val SHAPES = listOf(
            "OFF", "Line", "Rectangle", "Circle", "Polygon", "Arrow",
            "Ellipse", "Rounded Rectangle", "Bezier Curve", "Polyline", "Speech Bubble"
        )
        val CLOSED_SHAPES = setOf("Rectangle", "Circle", "Polygon", "Ellipse", "Rounded Rectangle", "Speech Bubble")
    }

    var activeShape: String = "OFF"
        set(value) { field = value.takeIf { it in SHAPES } ?: "OFF" }
    var fillShape: Boolean = false
    var polygonSides: Int = 6
        set(value) { field = value.coerceIn(3, 12) }
    var cornerRadius: Int = 20
        set(value) { field = value.coerceIn(0, 100) }
    var smartShapeEnabled: Boolean = false
    val smartShapeConfig: SmartShapeConfig = SmartShapeConfig()
    var isPopoverOpen: Boolean = false
        internal set

    val showsFill: Boolean get() = activeShape in CLOSED_SHAPES
}
