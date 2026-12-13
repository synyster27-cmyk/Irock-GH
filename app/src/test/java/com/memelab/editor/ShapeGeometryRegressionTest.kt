package com.memelab.editor

import android.graphics.PointF
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class ShapeGeometryRegressionTest {
    @Test fun rectangleCommandsAreClosedAndUseNormalizedBounds() {
        val commands = ShapeGeometryEngine.buildCommands(
            "Rectangle", PointF(80f, 60f), PointF(10f, 20f), ShapeToolState()
        )
        assertEquals(5, commands.size)
        assertEquals(VectorCommand.Move(10f, 20f), commands.first())
        assertEquals(VectorCommand.Close, commands.last())
    }

    @Test fun circleUsesEqualRadiiEvenWhenDragBoundsAreNotSquare() {
        val commands = ShapeGeometryEngine.buildCommands(
            "Circle", PointF(0f, 0f), PointF(100f, 60f), ShapeToolState()
        )
        val start = commands.first() as VectorCommand.Move
        val end = commands.filterIsInstance<VectorCommand.Cubic>().first()
        // The first cubic endpoint is the lower-most point of the circle.
        assertEquals(80f, start.x, 0.001f)
        assertEquals(60f, end.y, 0.001f)
        assertEquals(VectorCommand.Close, commands.last())
    }

    @Test fun polygonSideCountIsClampedToSupportedRange() {
        val state = ShapeToolState().apply { polygonSides = 100 }
        val commands = ShapeGeometryEngine.buildCommands(
            "Polygon", PointF(0f, 0f), PointF(100f, 100f), state
        )
        assertEquals(ShapeToolState.POLYGON_MAX + 1, commands.size)
        state.polygonSides = 1
        assertEquals(ShapeToolState.POLYGON_MIN, state.polygonSides)
    }

    @Test fun smartShapeRequiresMinimumHoldAndRecognizesStraightLine() {
        val points = (0..20).map { PointF(it * 5f, it * 2f) }
        val config = SmartShapeConfig(holdDelayMs = 300)
        assertNull(ShapeGeometryEngine.detectSmartShape(points, config, 299))
        assertEquals("Line", ShapeGeometryEngine.detectSmartShape(points, config, 300))
    }

    @Test fun unknownShapeReturnsNoCommands() {
        assertTrue(ShapeGeometryEngine.buildCommands(
            "Unknown", PointF(0f, 0f), PointF(10f, 10f), ShapeToolState()
        ).isEmpty())
    }
}
