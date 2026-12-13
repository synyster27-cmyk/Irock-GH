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

/**
 * Per-shape toggles shown in the ibis Paint X Shape Tool panel.
 * ibis keeps these separately for every shape, so switching shapes restores that shape's own switches.
 */
data class ShapeOptions(
    /** Outline is painted by the currently selected brush instead of a plain vector stroke. */
    var drawLineByBrush: Boolean = false,
    var fill: Boolean = false,
    /** Anti-aliasing of the filled area (only editable while Fill is on). */
    var antiAlias: Boolean = true,
    /** Fill uses the current drawing color; otherwise [fillColor] is used. */
    var fillWithCurrentColor: Boolean = false,
    var fillColor: Int = 0xFF000000.toInt()
)

/** UI-facing state for the top-toolbar Shape Tool and its popover. */
class ShapeToolState {
    companion object {
        /** Order matches the ibis grid: 4 columns x 3 rows, OFF first. */
        val SHAPES = listOf(
            "OFF", "Line", "Rectangle", "Circle", "Polygon", "Arrow",
            "Ellipse", "Rounded Rectangle", "Bezier Curve", "Polyline", "Speech Bubble"
        )
        val CLOSED_SHAPES = setOf("Rectangle", "Circle", "Polygon", "Ellipse", "Rounded Rectangle", "Speech Bubble")
        /** Shapes that show the Fill rows in the panel (open Bezier/Polyline fill like ibis: the area is closed for filling only). */
        val FILLABLE_SHAPES = CLOSED_SHAPES + setOf("Bezier Curve", "Polyline")
        /** Shapes ibis marks with the yellow "premium" dot in the grid. */
        val MARKED_SHAPES = setOf("Arrow", "Rounded Rectangle", "Speech Bubble")
        const val POLYGON_MIN = 3
        const val POLYGON_MAX = 32

        fun supportsFill(shape: String) = shape in FILLABLE_SHAPES

        private fun defaultsFor(shape: String) = ShapeOptions(
            drawLineByBrush = shape == "Line" || shape == "Bezier Curve",
            antiAlias = shape != "Rectangle"
        )
    }

    private val optionsByShape = HashMap<String, ShapeOptions>()

    /** Options object for [shape] (created with the ibis defaults on first use). */
    fun optionsFor(shape: String): ShapeOptions = optionsByShape.getOrPut(shape) { defaultsFor(shape) }

    var activeShape: String = "OFF"
        set(value) { field = value.takeIf { it in SHAPES } ?: "OFF" }

    /** Options of the currently selected shape (OFF returns a throw-away default object). */
    val activeOptions: ShapeOptions get() = optionsFor(activeShape)

    /** Backwards-compatible alias for the active shape's Fill switch. */
    var fillShape: Boolean
        get() = activeShape != "OFF" && activeOptions.fill
        set(value) { if (activeShape != "OFF") activeOptions.fill = value }

    var polygonSides: Int = POLYGON_MIN
        set(value) { field = value.coerceIn(POLYGON_MIN, POLYGON_MAX) }
    var cornerRadius: Int = 20
        set(value) { field = value.coerceIn(0, 100) }
    var smartShapeEnabled: Boolean = false
    val smartShapeConfig: SmartShapeConfig = SmartShapeConfig()
    var isPopoverOpen: Boolean = false
        internal set

    val showsFill: Boolean get() = supportsFill(activeShape)
}
