package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Native editable .ava project: each layer is stored separately with its settings. */
object AvaProjectIO {
    data class Snapshot(
        val layers: MutableList<CanvasElement>,
        val activeIndex: Int,
        val tree: LayerTree?,
        val toolSettings: JSONObject?,
        val vectorDocument: VectorDocument?
    ) {
        fun dispose() {
            layers.forEach { layer ->
                val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            tree?.let { AvaProjectIO.disposeMasks(it.roots) }
        }
    }

    internal fun disposeMasks(nodes: List<LayerNode>) {
        nodes.forEach { node ->
            node.maskBitmap?.takeUnless { it.isRecycled }?.recycle()
            node.maskBitmap = null
            if (node is LayerFolder) disposeMasks(node.children)
        }
    }

    /**
     * Decodes a stored layer/mask PNG into a MUTABLE ARGB_8888 bitmap.
     *
     * BitmapFactory returns IMMUTABLE bitmaps by default. Every editing tool wraps the active layer
     * in `Canvas(bitmap)`, which throws "Immutable bitmap passed to Canvas constructor" for an
     * immutable bitmap, so a reopened project crashed on the first stroke commit.
     */
    private fun decodeMutableBitmap(bytes: ByteArray): Bitmap? {
        val options = android.graphics.BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = true
        }
        val decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (decoded.isMutable && decoded.config == Bitmap.Config.ARGB_8888) return decoded
        val copy = try { decoded.copy(Bitmap.Config.ARGB_8888, true) } finally { decoded.recycle() }
        return copy
    }

    fun save(file: File, layers: List<CanvasElement>, activeIndex: Int, tree: LayerTree? = null, toolSettings: JSONObject? = null, vectorDocument: VectorDocument? = null): Boolean =
        saveInternal(file, layers, activeIndex, tree, toolSettings, vectorDocument)

    fun saveSnapshot(file: File, snapshot: Snapshot): Boolean = try {
        saveInternal(file, snapshot.layers, snapshot.activeIndex, snapshot.tree, snapshot.toolSettings, snapshot.vectorDocument)
    } finally { snapshot.dispose() }

    private fun saveInternal(file: File, layers: List<CanvasElement>, activeIndex: Int, tree: LayerTree?, toolSettings: JSONObject?, vectorDocument: VectorDocument?): Boolean = try {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".writing")
        temp.delete()
        val output = FileOutputStream(temp)
        val zip = ZipOutputStream(output)
        try {
            val meta = JSONObject().put("format", "AVA_PROJECT").put("version", 2).put("active", activeIndex)
            val rows = JSONArray()
            layers.forEachIndexed { i, layer ->
                val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
                val imageName = "layers/$i.png"
                zip.putNextEntry(ZipEntry(imageName)); bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
                val matrix = FloatArray(9); layer.transform.getValues(matrix)
                val row = JSONObject().put("stableId", layer.stableId).put("name", layer.name).put("visible", layer.visible)
                    .put("locked", layer.locked).put("opacity", layer.opacity)
                    .put("blend", layer.blendMode.name).put("fx", layer.fx.name).put("tone", layer.screenTone.name)
                    .put("matrix", JSONArray(matrix.toList())).put("image", imageName).put("clipToBelow", layer.clipToBelow).put("alphaLocked", layer.alphaLocked).put("referenceLayer", layer.referenceLayer)
                    .put("type", if (layer is ImageLayer) "image" else "paint")
                row.put("repeat", JSONObject().put("mode", layer.repeatTransform.mode)
                    .put("repeatX", layer.repeatTransform.repeatX).put("repeatY", layer.repeatTransform.repeatY)
                    .put("phaseX", layer.repeatTransform.phaseX).put("phaseY", layer.repeatTransform.phaseY))
                if (layer is ImageLayer) {
                    row.put("bounds", JSONArray(listOf(layer.bounds.left, layer.bounds.top, layer.bounds.right, layer.bounds.bottom)))
                    layer.textData?.let { row.put("textData", it) }
                }
                if (layer is PaintLayer) row.put("role", layer.role ?: JSONObject.NULL).put("clipToBase", layer.clipToBase)
                rows.put(row)
            }
            meta.put("layers", rows)
            if (toolSettings != null) meta.put("toolSettings", toolSettings)
            if (vectorDocument != null) meta.put("vectorDocument", vectorDocument.toJson())
            if (tree != null) {
                val indexes = java.util.IdentityHashMap<CanvasElement, Int>()
                layers.forEachIndexed { index, layer -> indexes[layer] = index }
                var maskCounter = 0
                /** Layer / folder / adjustment masks are part of the editable document; store them next to the layers. */
                fun writeMask(node: LayerNode, row: JSONObject): JSONObject {
                    val mask = node.maskBitmap?.takeUnless { it.isRecycled } ?: return row
                    val name = "masks/${maskCounter++}.png"
                    zip.putNextEntry(ZipEntry(name)); mask.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
                    return row.put("mask", name).put("maskEnabled", node.maskEnabled)
                }
                fun encode(nodes: List<LayerNode>): JSONArray {
                    val out = JSONArray()
                    nodes.forEach { node ->
                        when (node) {
                            is LayerLeaf -> out.put(writeMask(node, JSONObject().put("kind", "layer").put("index", indexes[node.layer] ?: -1)))
                            is AdjustmentLayerNode -> out.put(writeMask(node, JSONObject().put("kind", "adjustment").put("name", node.name)
                                .put("adjustment", node.kind.name).put("hue", node.hue).put("saturation", node.saturation)
                                .put("master", JSONArray(node.masterCurve.toList())).put("red", JSONArray(node.redCurve.toList()))
                                .put("green", JSONArray(node.greenCurve.toList())).put("blue", JSONArray(node.blueCurve.toList()))
                                .put("visible", node.visible).put("opacity", node.opacity)))
                            is LayerFolder -> out.put(writeMask(node, JSONObject().put("kind", "folder").put("name", node.name)
                                .put("visible", node.visible).put("opacity", node.opacity)
                                .put("blendMode", node.blendMode.name).put("clipToBelow", node.clipToBelow)
                                .put("collapsed", node.collapsed).put("referenceLayer", node.referenceLayer).put("children", encode(node.children))))
                        }
                    }
                    return out
                }
                meta.put("layerTree", encode(tree.roots))
            }
            zip.putNextEntry(ZipEntry("project.json")); zip.write(meta.toString().toByteArray(Charsets.UTF_8)); zip.closeEntry()
        } catch (error: Throwable) {
            runCatching { zip.close() }
            throw error
        }
        try {
            zip.finish()
            zip.flush()
            output.fd.sync()
        } finally {
            runCatching { zip.close() }
        }
        if (!temp.exists() || temp.length() <= 0L) { temp.delete(); false }
        else if (AtomicProjectFile.replace(temp, file)) true
        else { temp.delete(); false }
    } catch (error: Throwable) {
            AvaDiagnostics.record("AvaProjectIO", "Project operation failed; preserving fallback behavior", error)
        runCatching { File(file.parentFile, file.name + ".writing").delete() }
        false
    }

    /** Lightweight integrity check used before rotating the Gallery's last-known-good backup. */
    fun isValidProjectFile(file: File): Boolean = try {
        if (!file.isFile || file.length() !in 1..(512L * 1024L * 1024L)) return false
        java.util.zip.ZipFile(file).use { archive ->
            val names = HashSet<String>()
            var count = 0
            var total = 0L
            val buffer = ByteArray(32 * 1024)
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                count++
                if (count > 512) return false
                names.add(entry.name)
                if (!entry.isDirectory) archive.getInputStream(entry).use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > 512L * 1024L * 1024L) return false
                    }
                }
            }
            val metaEntry = archive.getEntry("project.json") ?: return false
            val meta = JSONObject(archive.getInputStream(metaEntry).bufferedReader(Charsets.UTF_8).use { it.readText() })
            if (meta.optString("format") != "AVA_PROJECT" || meta.optInt("version", 1) !in 1..2) return false
            val rows = meta.optJSONArray("layers") ?: return false
            if (rows.length() == 0) return false
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: return false
                if (!names.contains(row.optString("image"))) return false
            }
            fun masksValid(nodes: org.json.JSONArray): Boolean {
                for (i in 0 until nodes.length()) {
                    val node = nodes.optJSONObject(i) ?: continue
                    val mask = node.optString("mask")
                    if (mask.isNotBlank() && !names.contains(mask)) return false
                    val children = node.optJSONArray("children")
                    if (children != null && !masksValid(children)) return false
                }
                return true
            }
            val tree = meta.optJSONArray("layerTree")
            tree == null || masksValid(tree)
        }
    } catch (error: Throwable) { AvaDiagnostics.record("AvaProjectIO", "Project validation failed", error); false }

    data class Loaded(val layers: MutableList<CanvasElement>, val activeIndex: Int, val tree: LayerTree? = null, val toolSettings: JSONObject? = null, val vectorDocument: VectorDocument? = null)
    /**
     * Reads an .ava project. Every bitmap that is decoded is tracked, so a corrupt / partially readable
     * file releases whatever it already allocated instead of leaking it, and an OutOfMemoryError while
     * decoding a large project is reported as a failed load rather than killing the process.
     */
    fun load(file: File): Loaded? {
        val owned = mutableListOf<Bitmap>()
        var success = false
        try {
            val loaded = loadInternal(file, owned)
            success = loaded != null
            return loaded
        } catch (error: Exception) {
            AvaDiagnostics.record("AvaProjectIO", "Project read/write operation failed", error)
            return null
        } catch (error: OutOfMemoryError) { AvaDiagnostics.record("AvaProjectIO", "Insufficient memory during project operation", error)
            return null
        } finally {
            if (!success) owned.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun loadInternal(file: File, owned: MutableList<Bitmap>): Loaded? {
        require(file.exists() && file.isFile && file.length() in 1..(512L * 1024L * 1024L))
        val entries = HashMap<String, ByteArray>()
        var totalUncompressed = 0L
        var entryCount = 0
        ZipInputStream(FileInputStream(file)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= 512) { "Project contains too many entries" }
                if (!entry.isDirectory) {
                    val bytes = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(32 * 1024)
                    var entryBytes = 0L
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        entryBytes += count
                        totalUncompressed += count
                        require(entryBytes <= 256L * 1024L * 1024L && totalUncompressed <= 512L * 1024L * 1024L) { "Project archive is too large" }
                        bytes.write(buffer, 0, count)
                    }
                    entries[entry.name] = bytes.toByteArray()
                }
                zip.closeEntry()
            }
        }
        val meta = JSONObject(String(entries["project.json"] ?: return null, Charsets.UTF_8))
        require(meta.optString("format") == "AVA_PROJECT")
        require(meta.optInt("version", 1) in 1..2) { "Unsupported Ava project version" }
        val result = mutableListOf<CanvasElement>(); val rows = meta.getJSONArray("layers")
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i); val bytes = entries[r.getString("image")] ?: return null
            val bitmap = decodeMutableBitmap(bytes) ?: return null
            owned.add(bitmap)
            val layer: CanvasElement = if (r.optString("type") == "image") {
                val b = r.getJSONArray("bounds")
                ImageLayer(r.optString("name", "Image layer"), bitmap,
                    android.graphics.RectF(b.getDouble(0).toFloat(), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat()),
                    stableId = r.optString("stableId").takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString(),
                    textData = r.optString("textData").takeIf { it.isNotBlank() })
            } else PaintLayer(r.optString("name", "Paint layer"), bitmap, role = r.optString("role").takeIf { it.isNotBlank() && it != "null" }, clipToBase = r.optBoolean("clipToBase", false), alphaLocked = r.optBoolean("alphaLocked", false), referenceLayer = r.optBoolean("referenceLayer", false), stableId = r.optString("stableId").takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString())
            layer.visible = r.optBoolean("visible", true); layer.locked = r.optBoolean("locked", false)
            layer.opacity = r.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f)
            layer.blendMode = runCatching { LayerBlendMode.valueOf(r.optString("blend", "NORMAL")) }.getOrDefault(LayerBlendMode.NORMAL)
            layer.clipToBelow = r.optBoolean("clipToBelow", false)
            layer.alphaLocked = r.optBoolean("alphaLocked", false); layer.referenceLayer = r.optBoolean("referenceLayer", false)
            r.optJSONObject("repeat")?.let { repeat ->
                layer.repeatTransform.mode = repeat.optString("mode", "Off")
                layer.repeatTransform.repeatX = repeat.optBoolean("repeatX", false)
                layer.repeatTransform.repeatY = repeat.optBoolean("repeatY", false)
                layer.repeatTransform.phaseX = repeat.optInt("phaseX", 0)
                layer.repeatTransform.phaseY = repeat.optInt("phaseY", 0)
            }
            layer.fx = runCatching { LayerFx.valueOf(r.optString("fx", "NONE")) }.getOrDefault(LayerFx.NONE)
            layer.screenTone = runCatching { ScreenTone.valueOf(r.optString("tone", "NONE")) }.getOrDefault(ScreenTone.NONE)
            val a = r.optJSONArray("matrix")
            if (a != null && a.length() == 9) { val values = FloatArray(9) { a.getDouble(it).toFloat() }; layer.transform.setValues(values) }
            result.add(layer)
        }
        if (result.isEmpty()) return null
        val treeJson = meta.optJSONArray("layerTree")
        val tree = if (treeJson != null) {
            fun decode(rows: JSONArray): MutableList<LayerNode> {
                val nodes = mutableListOf<LayerNode>()
                for (j in 0 until rows.length()) {
                    val item = rows.optJSONObject(j) ?: continue
                    fun <T : LayerNode> T.withMask(): T {
                        val maskName = item.optString("mask")
                        if (maskName.isNotBlank()) {
                            entries[maskName]?.let { maskBytes -> decodeMutableBitmap(maskBytes) }?.let { mask ->
                                owned.add(mask); maskBitmap = mask
                                maskEnabled = item.optBoolean("maskEnabled", true)
                            }
                        }
                        return this
                    }
                    if (item.optString("kind") == "adjustment") {
                        fun curve(key: String): FloatArray {
                            val values = item.optJSONArray(key) ?: return AdjustmentLayerNode.identityCurve()
                            if (values.length() != 256) return AdjustmentLayerNode.identityCurve()
                            return FloatArray(256) { values.optDouble(it, it / 255.0).toFloat().coerceIn(0f,1f) }
                        }
                        nodes.add(AdjustmentLayerNode(
                            name=item.optString("name", "Adjustment"),
                            kind=runCatching { AdjustmentKind.valueOf(item.optString("adjustment", "CURVES")) }.getOrDefault(AdjustmentKind.CURVES),
                            hue=item.optDouble("hue",0.0).toFloat(), saturation=item.optDouble("saturation",0.0).toFloat(),
                            masterCurve=curve("master"), redCurve=curve("red"), greenCurve=curve("green"), blueCurve=curve("blue"),
                            visible=item.optBoolean("visible",true), opacity=item.optDouble("opacity",1.0).toFloat().coerceIn(0f,1f)
                        ).withMask())
                    } else if (item.optString("kind") == "folder") {
                        val folder = LayerFolder(
                            name = item.optString("name", "Folder"),
                            children = decode(item.optJSONArray("children") ?: JSONArray()),
                            visible = item.optBoolean("visible", true),
                            opacity = item.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
                            blendMode = runCatching { FolderBlendMode.valueOf(item.optString("blendMode", "PASS_THROUGH")) }.getOrDefault(FolderBlendMode.PASS_THROUGH),
                            clipToBelow = item.optBoolean("clipToBelow", false),
                            collapsed = item.optBoolean("collapsed", false),
                            referenceLayer = item.optBoolean("referenceLayer", false)
                        )
                        nodes.add(folder.withMask())
                    } else {
                        val index = item.optInt("index", -1)
                        if (index in result.indices) nodes.add(LayerLeaf(result[index]).withMask())
                    }
                }
                return nodes
            }
            LayerTree(decode(treeJson)).also { decoded ->
                // A raster layer that the stored tree does not reference would otherwise be restored without a
                // tree node: it would not render and would leak. Keep it by appending it at the top level.
                val referenced = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<CanvasElement, Boolean>())
                referenced.addAll(decoded.flattenedLayers())
                result.forEach { if (it !in referenced) decoded.roots.add(LayerLeaf(it)) }
            }
        } else LayerTree.fromFlat(result)
        return Loaded(result, meta.optInt("active", result.lastIndex).coerceIn(result.indices), tree, meta.optJSONObject("toolSettings"), meta.optJSONObject("vectorDocument")?.let(VectorDocument::fromJson))
    }
}
