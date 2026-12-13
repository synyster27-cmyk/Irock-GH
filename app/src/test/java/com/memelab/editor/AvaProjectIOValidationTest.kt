package com.memelab.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AvaProjectIOValidationTest {
    private fun projectZip(file: File, metadata: String, entries: Map<String, ByteArray>) {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("project.json"))
            zip.write(metadata.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    @Test fun acceptsWellFormedProjectWithReferencedLayerAndMask() {
        val dir = Files.createTempDirectory("ava-valid-").toFile()
        try {
            val file = File(dir, "valid.ava")
            val json = """{"format":"AVA_PROJECT","version":2,"layers":[{"image":"layers/0.png"}],"layerTree":[{"mask":"masks/0.png","children":[] }]}"""
            projectZip(file, json, mapOf("layers/0.png" to byteArrayOf(1, 2, 3), "masks/0.png" to byteArrayOf(4, 5)))
            assertTrue(AvaProjectIO.isValidProjectFile(file))
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsProjectWithMissingLayerImage() {
        val dir = Files.createTempDirectory("ava-missing-layer-").toFile()
        try {
            val file = File(dir, "missing.ava")
            projectZip(file, """{"format":"AVA_PROJECT","version":2,"layers":[{"image":"layers/0.png"}]}""", emptyMap())
            assertFalse(AvaProjectIO.isValidProjectFile(file))
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsProjectWithMissingNestedMask() {
        val dir = Files.createTempDirectory("ava-missing-mask-").toFile()
        try {
            val file = File(dir, "missing-mask.ava")
            val json = """{"format":"AVA_PROJECT","version":2,"layers":[{"image":"layers/0.png"}],"layerTree":[{"children":[{"mask":"masks/child.png"}]}]}"""
            projectZip(file, json, mapOf("layers/0.png" to byteArrayOf(1)))
            assertFalse(AvaProjectIO.isValidProjectFile(file))
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsUnsupportedVersionAndWrongFormat() {
        val dir = Files.createTempDirectory("ava-schema-").toFile()
        try {
            val unsupported = File(dir, "unsupported.ava")
            projectZip(unsupported, """{"format":"AVA_PROJECT","version":99,"layers":[{"image":"layer.png"}]}""", mapOf("layer.png" to byteArrayOf(1)))
            assertFalse(AvaProjectIO.isValidProjectFile(unsupported))

            val wrongFormat = File(dir, "wrong-format.ava")
            projectZip(wrongFormat, """{"format":"NOT_AVA","version":2,"layers":[{"image":"layer.png"}]}""", mapOf("layer.png" to byteArrayOf(1)))
            assertFalse(AvaProjectIO.isValidProjectFile(wrongFormat))
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectsNonZipAndEmptyFiles() {
        val dir = Files.createTempDirectory("ava-not-zip-").toFile()
        try {
            val empty = File(dir, "empty.ava").apply { createNewFile() }
            val text = File(dir, "text.ava").apply { writeText("not a zip") }
            assertFalse(AvaProjectIO.isValidProjectFile(empty))
            assertFalse(AvaProjectIO.isValidProjectFile(text))
        } finally { dir.deleteRecursively() }
    }
}
