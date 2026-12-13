package com.memelab.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AtomicProjectFileTest {
    @Test fun replacePublishesNewFileWithoutDeleteFirstWindow() {
        val dir = Files.createTempDirectory("ava-atomic-").toFile()
        try {
            val source = File(dir, "project.tmp").apply { writeText("new-project") }
            val destination = File(dir, "project.ava").apply { writeText("old-project") }

            assertTrue(AtomicProjectFile.replace(source, destination))
            assertEquals("new-project", destination.readText())
            assertFalse(source.exists())
        } finally { dir.deleteRecursively() }
    }

    @Test fun emptySourceIsRejectedAndExistingDestinationIsPreserved() {
        val dir = Files.createTempDirectory("ava-atomic-empty-").toFile()
        try {
            val source = File(dir, "project.tmp").apply { createNewFile() }
            val destination = File(dir, "project.ava").apply { writeText("known-good") }

            assertFalse(AtomicProjectFile.replace(source, destination))
            assertEquals("known-good", destination.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test fun crossDirectoryReplacementIsRejected() {
        val root = Files.createTempDirectory("ava-atomic-cross-").toFile()
        val sourceDir = File(root, "source").apply { mkdirs() }
        val destinationDir = File(root, "destination").apply { mkdirs() }
        try {
            val source = File(sourceDir, "project.tmp").apply { writeText("new") }
            val destination = File(destinationDir, "project.ava").apply { writeText("old") }

            assertFalse(AtomicProjectFile.replace(source, destination))
            assertEquals("old", destination.readText())
            assertEquals("new", source.readText())
        } finally { root.deleteRecursively() }
    }

    @Test fun syncAcceptsARegularFile() {
        val dir = Files.createTempDirectory("ava-atomic-sync-").toFile()
        try {
            val file = File(dir, "checkpoint.tmp").apply { writeText("checkpoint") }
            assertTrue(AtomicProjectFile.sync(file))
        } finally { dir.deleteRecursively() }
    }
}
