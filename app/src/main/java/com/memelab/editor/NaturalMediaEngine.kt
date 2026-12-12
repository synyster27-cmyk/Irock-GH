package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Deterministic, raster-based natural-media finishing pass for a completed brush stroke. */
object NaturalMediaEngine {
    val modes = listOf("None", "Watercolor", "Oil Paint", "Dry Brush")

    fun apply(
        stroke: Bitmap,
        destination: Bitmap,
        mode: String,
        wetnessPct: Int,
        pigmentPct: Int,
        paperGrainPct: Int,
        colorPickupPct: Int
    ) {
        if (mode !in modes || mode == "None" || stroke.isRecycled || destination.isRecycled) return
        if (stroke.width != destination.width || stroke.height != destination.height) return
        val w = stroke.width; val h = stroke.height
        val src = IntArray(w * h)
        stroke.getPixels(src, 0, w, 0, 0, w, h)
        val base = if (colorPickupPct > 0 && mode == "Oil Paint") IntArray(w * h).also { destination.getPixels(it, 0, w, 0, 0, w, h) } else null
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) for (x in 0 until w) if ((src[y*w+x] ushr 24) > 2) {
            minX = min(minX, x); minY = min(minY, y); maxX = max(maxX, x); maxY = max(maxY, y)
        }
        if (maxX < minX) return
        val wet = wetnessPct.coerceIn(0,100) / 100f
        val pigment = pigmentPct.coerceIn(0,100) / 100f
        val grain = paperGrainPct.coerceIn(0,100) / 100f
        val pickup = colorPickupPct.coerceIn(0,100) / 100f
        val radius = if (mode == "Watercolor") if (wet > .65f) 2 else 1 else 0
        val out = src.copyOf()
        for (y in minY..maxY) for (x in minX..maxX) {
            val idx = y*w+x; val c = src[idx]; val a = c ushr 24
            if (a == 0) continue
            val r = Color.red(c).toFloat(); val g = Color.green(c).toFloat(); val b = Color.blue(c).toFloat()
            var rr = r; var gg = g; var bb = b; var aa = a.toFloat()
            val noise = hashNoise(x, y)
            when (mode) {
                "Watercolor" -> {
                    var edge = 0f
                    for (oy in -1..1) for (ox in -1..1) if (ox != 0 || oy != 0) {
                        val nx = (x+ox).coerceIn(0,w-1); val ny = (y+oy).coerceIn(0,h-1)
                        val na = src[ny*w+nx] ushr 24
                        edge = max(edge, abs(a-na) / 255f)
                    }
                    if (radius > 0) {
                        var sr=0f; var sg=0f; var sb=0f; var count=0
                        for (oy in -radius..radius) for (ox in -radius..radius) {
                            val nc=src[(y+oy).coerceIn(0,h-1)*w+(x+ox).coerceIn(0,w-1)]
                            if ((nc ushr 24)>0) { sr+=Color.red(nc); sg+=Color.green(nc); sb+=Color.blue(nc); count++ }
                        }
                        if (count>0) { val mix=wet*.30f; rr=rr*(1-mix)+sr/count*mix; gg=gg*(1-mix)+sg/count*mix; bb=bb*(1-mix)+sb/count*mix }
                    }
                    val pooling = edge * wet * pigment * .42f
                    rr *= 1f-pooling; gg *= 1f-pooling; bb *= 1f-pooling
                    val paper = 1f - grain * (.12f + noise*.24f)
                    aa *= paper
                    aa = (aa * (1f - wet*.12f) + a*wet*.12f).coerceIn(0f,255f)
                }
                "Oil Paint" -> {
                    val bristle = if (((x*7 + y*13) % 19) < (2 + (grain*5).toInt())) .42f else 1f
                    val body = .88f + noise*.12f
                    rr *= body; gg *= body; bb *= body
                    aa *= bristle * (.72f + pigment*.28f)
                    if (base != null && pickup > 0f) {
                        val under=base[idx]
                        if ((under ushr 24)>0) {
                            rr=rr*(1-pickup*.55f)+Color.red(under)*pickup*.55f
                            gg=gg*(1-pickup*.55f)+Color.green(under)*pickup*.55f
                            bb=bb*(1-pickup*.55f)+Color.blue(under)*pickup*.55f
                        }
                    }
                }
                "Dry Brush" -> {
                    val stripe = ((x + y*3) % 11) / 11f
                    val gap = if (stripe < grain*.58f) .30f else 1f
                    aa *= gap * (.55f + pigment*.45f)
                    val shade=.92f+noise*.12f; rr*=shade; gg*=shade; bb*=shade
                }
            }
            out[idx] = Color.argb(aa.toInt().coerceIn(0,255), rr.toInt().coerceIn(0,255), gg.toInt().coerceIn(0,255), bb.toInt().coerceIn(0,255))
        }
        stroke.setPixels(out, 0, w, 0, 0, w, h)
    }

    private fun hashNoise(x: Int, y: Int): Float {
        var n = x * 374761393 + y * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0xFFFF) / 65535f
    }
}
