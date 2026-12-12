package com.memelab.editor

import org.json.JSONArray
import org.json.JSONObject

/** Versioned, bounded import/export and recent-color helpers for AVA's color library. */
object ColorLibraryEngine {
    const val FORMAT = "ava-color-library"
    const val VERSION = 1
    const val MAX_PALETTES = 300
    const val MAX_COLORS_PER_PALETTE = 32
    const val MAX_HISTORY = 40
    const val MAX_SWATCHES = 200

    data class Library(
        val palettes: List<AdvancedColorStudio.Palette>,
        val swatches: List<Int>
    )

    fun encode(palettes: List<AdvancedColorStudio.Palette>, swatches: List<Int>): String {
        require(palettes.size <= MAX_PALETTES) { "Too many palettes to export" }
        val items = JSONArray()
        palettes.forEach { palette ->
            require(palette.name.isNotBlank() && palette.name.length <= 64) { "Palette names must be 1–64 characters" }
            require(palette.colors.isNotEmpty() && palette.colors.size <= MAX_COLORS_PER_PALETTE) { "Each palette must contain 1–32 colors" }
            items.put(JSONObject().put("name", palette.name).put("colors", JSONArray(palette.colors)))
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("palettes", items)
            .put("swatches", JSONArray(swatches.distinct().take(MAX_SWATCHES)))
            .toString(2)
    }

    fun decode(raw: String): Library {
        require(raw.length <= 512_000) { "Color library file is too large" }
        val root = JSONObject(raw)
        require(root.optString("format") == FORMAT) { "This is not an AVA color library" }
        require(root.optInt("version", 0) == VERSION) { "Unsupported color library version" }
        val array = root.optJSONArray("palettes") ?: JSONArray()
        require(array.length() <= MAX_PALETTES) { "Color library contains too many palettes" }
        val palettes = ArrayList<AdvancedColorStudio.Palette>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: throw IllegalArgumentException("Invalid palette entry")
            val name = item.optString("name", "Palette ${i + 1}").trim()
            require(name.isNotEmpty() && name.length <= 64) { "Invalid palette name" }
            val colors = item.optJSONArray("colors") ?: throw IllegalArgumentException("Palette '$name' has no colors")
            require(colors.length() in 1..MAX_COLORS_PER_PALETTE) { "Palette '$name' must contain 1–32 colors" }
            val values = (0 until colors.length()).map { index -> colors.getInt(index) }
            palettes.add(AdvancedColorStudio.Palette(name, values))
        }
        val swatchArray = root.optJSONArray("swatches") ?: JSONArray()
        require(swatchArray.length() <= MAX_SWATCHES) { "Too many saved swatches" }
        val swatches = (0 until swatchArray.length()).map { swatchArray.getInt(it) }.distinct()
        return Library(palettes, swatches)
    }

    /** Most recent first; duplicates move to the front. */
    fun addToHistory(history: List<Int>, color: Int): List<Int> =
        (listOf(color) + history.filter { it != color }).take(MAX_HISTORY)

    fun addSwatch(swatches: List<Int>, color: Int): List<Int> =
        (swatches + color).distinct().takeLast(MAX_SWATCHES)
}
