package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AvaProjectIORoundTripTest {
    @Test fun savesAndRestoresNestedTreeMasksVectorDataAndMutableLayerBitmaps() {
        val directory = Files.createTempDirectory("ava-roundtrip-").toFile()
        val file = File(directory, "roundtrip.ava")
        val bitmap = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        val mask = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val paint = PaintLayer("Paint", bitmap)
        val leaf = LayerLeaf(paint).apply {
            maskBitmap = mask
            maskEnabled = false
        }
        val folder = LayerFolder("Nested Group", mutableListOf(leaf), opacity = 0.65f)
        val tree = LayerTree(mutableListOf(folder, AdjustmentLayerNode(name = "Curves", hue = 12f)))
        val vectors = VectorDocument().apply {
            addLayer("Ink")
            addObject(listOf(VectorCommand.Move(1f, 2f), VectorCommand.Line(8f, 9f)), name = "Stroke")
        }
        val settings = JSONObject().put("brushSize", 17)

        try {
            assertTrue(AvaProjectIO.save(file, listOf(paint), 0, tree, settings, vectors))
            assertTrue(AvaProjectIO.isValidProjectFile(file))
            val loaded = AvaProjectIO.load(file)
            assertNotNull(loaded)
            val restored = requireNotNull(loaded)
            assertEquals(1, restored.layers.size)
            val loadedBitmap = (restored.layers.single() as PaintLayer).bitmap
            assertTrue(loadedBitmap.isMutable)
            assertEquals(Color.MAGENTA, loadedBitmap.getPixel(1, 1))
            assertEquals(17, restored.toolSettings?.optInt("brushSize"))
            assertEquals("Ink", restored.vectorDocument?.layers?.single()?.name)
            assertEquals("Stroke", restored.vectorDocument?.layers?.single()?.objects?.single()?.name)

            val loadedFolder = restored.tree?.roots?.first() as LayerFolder
            assertEquals("Nested Group", loadedFolder.name)
            assertEquals(0.65f, loadedFolder.opacity, 0.001f)
            val loadedLeaf = loadedFolder.children.single() as LayerLeaf
            assertNotNull(loadedLeaf.maskBitmap)
            val loadedMask = requireNotNull(loadedLeaf.maskBitmap)
            assertTrue(loadedMask.isMutable)
            assertFalse(loadedLeaf.maskEnabled)
            assertEquals(Color.WHITE, loadedMask.getPixel(1, 1))

            restored.layers.forEach { layer ->
                when (layer) {
                    is PaintLayer -> if (!layer.bitmap.isRecycled) layer.bitmap.recycle()
                    is ImageLayer -> if (!layer.bitmap.isRecycled) layer.bitmap.recycle()
                }
            }
            AvaProjectIO.disposeMasks(restored.tree?.roots.orEmpty())
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
            if (!mask.isRecycled) mask.recycle()
            directory.deleteRecursively()
        }
    }

    @Test fun failedLoadReturnsNullForTruncatedArchive() {
        val directory = Files.createTempDirectory("ava-truncated-").toFile()
        try {
            val file = File(directory, "broken.ava")
            file.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            assertNull(AvaProjectIO.load(file))
        } finally {
            directory.deleteRecursively()
        }
    }
}
