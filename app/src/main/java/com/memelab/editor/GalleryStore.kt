package com.memelab.editor

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * On-device storage for the "My Gallery" screen.
 *
 * Everything lives in the app's private storage (no permissions needed):
 *   files/ava_gallery/index.json   names, dates and sizes of every project
 *   files/ava_gallery/<id>.ava     the editable project (layers, tool settings)
 *   files/ava_gallery/<id>.png     small thumbnail shown in the gallery
 *
 * None of this is part of the APK; it only uses phone storage as projects are saved.
 */
class GalleryStore(context: Context) {
    data class Entry(
        val id: String,
        val name: String,
        val created: Long,
        val modified: Long,
        val width: Int,
        val height: Int,
        /** Paper color used when the project is first created (ARGB). */
        val background: Int
    )

    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "ava_gallery").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val backupFile = File(dir, "index.json.bak")

    fun projectFile(id: String) = File(dir, "$id.ava")
    fun projectBackupFile(id: String) = File(dir, "$id.ava.bak")
    fun thumbFile(id: String) = File(dir, "$id.png")

    @Synchronized fun list(): List<Entry> = readAll().sortedByDescending { it.modified }

    @Synchronized fun get(id: String): Entry? = readAll().firstOrNull { it.id == id }

    /** Registers a new, empty project. The .ava file appears when the editor first saves it. */
    @Synchronized fun create(width: Int, height: Int, background: Int): Entry {
        val now = System.currentTimeMillis()
        val all = readAll().toMutableList()
        val entry = Entry(newId(), nextUntitledName(all), now, now, width, height, background)
        all.add(entry)
        writeAll(all)
        return entry
    }

    @Synchronized fun rename(id: String, newName: String) {
        val clean = newName.trim().take(MAX_NAME).ifEmpty { return }
        writeAll(readAll().map { if (it.id == id) it.copy(name = clean) else it })
    }

    /** Copies the project and its thumbnail. The copy is named "<name> copy" and appears first in the gallery. */
    @Synchronized fun duplicate(id: String): Entry? {
        val all = readAll().toMutableList()
        val source = all.firstOrNull { it.id == id } ?: return null
        val now = System.currentTimeMillis()
        val copy = source.copy(id = newId(), name = uniqueName("${source.name} copy", all), created = now, modified = now)
        try {
            val sourceProject = projectFile(source.id).takeIf { it.exists() } ?: projectBackupFile(source.id).takeIf { it.exists() }
            if (sourceProject != null) sourceProject.copyTo(projectFile(copy.id), overwrite = true)
            if (thumbFile(source.id).exists()) thumbFile(source.id).copyTo(thumbFile(copy.id), overwrite = true)
        } catch (error: Exception) {
            AvaDiagnostics.record("GalleryStore", "Gallery storage operation failed", error)
            projectFile(copy.id).delete(); thumbFile(copy.id).delete()
            return null
        }
        all.add(copy)
        writeAll(all)
        return copy
    }

    @Synchronized fun delete(ids: Collection<String>) {
        if (ids.isEmpty()) return
        ids.forEach { id ->
            projectFile(id).delete()
            File(dir, "$id.ava.tmp").delete()
            File(dir, "$id.ava.tmp.writing").delete()
            projectBackupFile(id).delete()
            File(dir, "$id.ava.bak.tmp").delete()
            thumbFile(id).delete()
            File(appContext.filesDir, "selection-session-$id.png").delete()
            File(appContext.filesDir, "gallery_recovery/$id").deleteRecursively()
        }
        writeAll(readAll().filterNot { it.id in ids })
    }

    /**
     * Called by the editor right after it wrote <id>.ava. Updates the modified date, stores the real
     * canvas size and writes a small thumbnail made from [composite] (the caller keeps ownership of it).
     */
    @Synchronized fun finishSave(id: String, composite: Bitmap?) {
        var w = 0
        var h = 0
        if (composite != null && !composite.isRecycled && composite.width > 0 && composite.height > 0) {
            w = composite.width; h = composite.height
            writeThumbnail(id, composite)
        }
        val now = System.currentTimeMillis()
        writeAll(readAll().map { if (it.id == id) it.copy(modified = now, width = if (w > 0) w else it.width, height = if (h > 0) h else it.height) else it })
    }

    private fun writeThumbnail(id: String, source: Bitmap) {
        val scale = THUMB_MAX.toFloat() / maxOf(source.width, source.height)
        val tw = (source.width * minOf(1f, scale)).toInt().coerceAtLeast(1)
        val th = (source.height * minOf(1f, scale)).toInt().coerceAtLeast(1)
        val small = if (tw == source.width && th == source.height) source else Bitmap.createScaledBitmap(source, tw, th, true)
        val tmp = File(dir, "$id.png.tmp")
        try {
            tmp.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (tmp.length() > 0L && AtomicProjectFile.sync(tmp)) {
                AtomicProjectFile.replace(tmp, thumbFile(id))
            }
        } catch (error: Exception) {
            AvaDiagnostics.record("GalleryStore", "Gallery storage operation failed", error)
            tmp.delete()
        } finally {
            tmp.delete()
            if (small !== source) small.recycle()
        }
    }

    // ── index.json ───────────────────────────────────────────────────────────────

    private fun parseIndex(file: File): List<Entry>? = try {
        if (!file.exists() || file.length() == 0L) null else {
            val out = mutableListOf<Entry>()
            val rows = JSONArray(file.readText())
            for (i in 0 until rows.length()) {
                val o = rows.getJSONObject(i)
                out.add(Entry(
                    id = o.getString("id"), name = o.optString("name", "Untitled"),
                    created = o.optLong("created"), modified = o.optLong("modified"),
                    width = o.optInt("w", 1080), height = o.optInt("h", 1920),
                    background = o.optInt("bg", -1)
                ))
            }
            out
        }
    } catch (error: Exception) { AvaDiagnostics.record("GalleryStore", "Gallery metadata read failed", error); null }

    /** Reads the real canvas size from the first layer PNG inside an .ava file (no pixels are decoded). */
    private fun projectSize(file: File): Pair<Int, Int>? = try {
        java.util.zip.ZipInputStream(file.inputStream().buffered()).use { zip ->
            var result: Pair<Int, Int>? = null
            while (result == null) {
                val e = zip.nextEntry ?: break
                if (e.name == "layers/0.png") {
                    val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeStream(zip, null, o)
                    if (o.outWidth > 0 && o.outHeight > 0) result = o.outWidth to o.outHeight
                }
            }
            result
        }
    } catch (error: Throwable) { AvaDiagnostics.record("GalleryStore", "Gallery thumbnail or project read failed", error); null }

    private fun readAll(): List<Entry> {
        // Main index first, then the backup written before every update.
        val parsed = (parseIndex(indexFile) ?: parseIndex(backupFile) ?: emptyList()).toMutableList()
        // Project files that lost their index row are shown instead of vanishing.
        dir.listFiles { f -> f.isFile && (f.name.endsWith(".ava") || f.name.endsWith(".ava.bak")) }?.forEach { f ->
            val id = f.name.removeSuffix(".ava.bak").removeSuffix(".ava")
            if (id !in parsed.map { it.id }.toSet()) {
                val size = projectSize(f)
                parsed.add(Entry(id, uniqueName("Recovered", parsed), f.lastModified(), f.lastModified(), size?.first ?: 1080, size?.second ?: 1920, -1))
            }
        }
        return parsed
    }

    private fun writeAll(entries: List<Entry>) {
        val rows = JSONArray()
        entries.forEach {
            rows.put(JSONObject().put("id", it.id).put("name", it.name).put("created", it.created).put("modified", it.modified)
                .put("w", it.width).put("h", it.height).put("bg", it.background))
        }
        val tmp = File(dir, "index.json.tmp")
        try {
            java.io.FileOutputStream(tmp).use { out ->
                out.write(rows.toString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            // Preserve the last good index through its own temp file before publishing the new one.
            if (indexFile.exists() && indexFile.length() > 0L) {
                val backupTemp = File(dir, "index.json.bak.tmp")
                runCatching {
                    indexFile.copyTo(backupTemp, overwrite = true)
                    AtomicProjectFile.sync(backupTemp)
                    AtomicProjectFile.replace(backupTemp, backupFile)
                }
            }
            if (!AtomicProjectFile.replace(tmp, indexFile)) tmp.delete()
        } catch (error: Exception) {
            AvaDiagnostics.record("GalleryStore", "Gallery storage operation failed", error)
            tmp.delete()
        }
    }

    // ── names ────────────────────────────────────────────────────────────────────

    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(12)

    private fun nextUntitledName(all: List<Entry>): String {
        val highest = all.mapNotNull { Regex("^Untitled(\\d+)$").find(it.name)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "Untitled${highest + 1}"
    }

    private fun uniqueName(base: String, all: List<Entry>): String {
        val names = all.map { it.name }.toSet()
        if (base !in names) return base
        var n = 2
        while ("$base $n" in names) n++
        return "$base $n"
    }

    companion object {
        @Volatile private var instance: GalleryStore? = null
        /** One store per process: the @Synchronized locks only protect callers that share the instance. */
        fun shared(context: Context): GalleryStore = instance ?: synchronized(this) { instance ?: GalleryStore(context.applicationContext).also { instance = it } }
        const val EXTRA_ID = "gallery_project_id"
        const val EXTRA_MODE = "gallery_project_mode"
        const val MODE_NEW = "new"
        const val MODE_EDIT = "edit"
        const val EXTRA_IMPORT_URI = "gallery_import_uri"
        const val MAX_NAME = 40
        private const val THUMB_MAX = 480
    }
}
