package com.memelab.editor

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class LayerTreeRegressionTest {
    private fun layer(name: String) = PaintLayer(
        name = name,
        bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
    )

    @Test fun flatteningPreservesRasterOrderAndSkipsAdjustmentNodes() {
        val bottom = layer("Bottom")
        val top = layer("Top")
        val folder = LayerFolder("Group", mutableListOf(LayerLeaf(top)))
        val adjustment = AdjustmentLayerNode(name = "Curves")
        val tree = LayerTree(mutableListOf(LayerLeaf(bottom), folder, adjustment))

        assertEquals(listOf(bottom, top), tree.flattenedLayers())
        bottom.bitmap.recycle()
        top.bitmap.recycle()
    }

    @Test fun wrapMovesOnlySiblingNodesIntoFolderAtOriginalPosition() {
        val first = layer("First")
        val second = layer("Second")
        val third = layer("Third")
        val tree = LayerTree.fromFlat(listOf(first, second, third))
        val firstNode = tree.roots[0]
        val secondNode = tree.roots[1]

        val folder = tree.wrap(listOf(firstNode, secondNode), "Grouped")

        assertEquals(2, tree.roots.size)
        assertSame(folder, tree.roots[0])
        assertEquals(listOf(first, second), tree.flattenedLayers().take(2))
        assertEquals(2, folder.children.size)
        listOf(first, second, third).forEach { it.bitmap.recycle() }
    }

    @Test fun removeFindsNestedLayerAndDoesNotRemoveUnrelatedNodes() {
        val nested = layer("Nested")
        val other = layer("Other")
        val folder = LayerFolder("Folder", mutableListOf(LayerLeaf(nested)))
        val tree = LayerTree(mutableListOf(folder, LayerLeaf(other)))
        val nestedNode = folder.children.single()

        assertSame(folder.children, tree.findParent(nestedNode))
        assertTrue(tree.remove(nestedNode))
        assertFalse(tree.remove(nestedNode))
        assertEquals(listOf(other), tree.flattenedLayers())
        nested.bitmap.recycle()
        other.bitmap.recycle()
    }
}
