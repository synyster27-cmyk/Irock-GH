package com.memelab.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GalleryStoreTest {
    @Test fun createRenameAndDeleteKeepGalleryIndexConsistent() {
        val context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "ava_gallery").deleteRecursively()
        val store = GalleryStore(context)
        val entry = store.create(1080, 1920, 0)
        try {
            assertNotNull(store.get(entry.id))
            assertEquals("Untitled1", store.get(entry.id)?.name)

            store.rename(entry.id, "Regression Test")
            assertEquals("Regression Test", store.get(entry.id)?.name)
            assertEquals(1080, store.get(entry.id)!!.width)
            assertEquals(1920, store.get(entry.id)!!.height)

            store.projectFile(entry.id).writeText("primary")
            store.projectBackupFile(entry.id).writeText("backup")
            store.thumbFile(entry.id).writeText("thumbnail")
            store.delete(listOf(entry.id))

            assertNull(store.get(entry.id))
            assertFalse(store.projectFile(entry.id).exists())
            assertFalse(store.projectBackupFile(entry.id).exists())
            assertFalse(store.thumbFile(entry.id).exists())
        } finally {
            store.delete(listOf(entry.id))
        }
    }

    @Test fun corruptPrimaryIndexFallsBackToLastGoodIndex() {
        val context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "ava_gallery").deleteRecursively()
        val store = GalleryStore(context)
        val entry = store.create(800, 1200, -1)
        try {
            store.rename(entry.id, "Saved Name")
            val index = File(File(context.filesDir, "ava_gallery"), "index.json")
            val backup = File(File(context.filesDir, "ava_gallery"), "index.json.bak")
            assertTrue(backup.isFile && backup.length() > 0L)
            index.writeText("{corrupt")

            // The backup contains the previously committed index, so the entry remains discoverable.
            assertNotNull(store.get(entry.id))
        } finally { store.delete(listOf(entry.id)) }
    }

    @Test fun deleteWithNoIdsDoesNotChangeExistingEntries() {
        val context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "ava_gallery").deleteRecursively()
        val store = GalleryStore(context)
        val entry = store.create(640, 960, -1)
        try {
            store.delete(emptyList())
            assertTrue(store.list().any { it.id == entry.id })
        } finally { store.delete(listOf(entry.id)) }
    }
}
