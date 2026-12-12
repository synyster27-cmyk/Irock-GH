package com.memelab.editor

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Extra Filter-panel effects (Stylize + Color tabs). Pure Kotlin pixel code, no dependencies.
 * [amount] and [detail] are the two panel sliders (1..100 / 0..360 for angles). [scale] < 1 means [source] is a reduced draft,
 * so pixel distances shrink with it. A superseded job is stopped through [isCancelled].
 */
object StylizeFilters {
    val ids = setOf("emboss", "outline", "vignette", "noise", "chromatic", "glow", "sepia", "threshold", "posterize", "glitch", "sketch")

    fun apply(source: Bitmap, id: String, amount: Int, detail: Int, scale: Float, isCancelled: () -> Boolean): Bitmap {
        val w = source.width; val h = source.height
        val src = IntArray(w * h); source.getPixels(src, 0, w, 0, 0, w, h)
        val k = amount.coerceIn(1, 100) / 100f
        val out = when (id) {
            "emboss" -> emboss(src, w, h, k, detail, scale, isCancelled)
            "outline" -> outline(src, w, h, k, detail, isCancelled)
            "vignette" -> vignette(src, w, h, k, detail)
            "noise" -> noise(src, w, h, k, detail, scale)
            "chromatic" -> chromatic(src, w, h, k, detail, scale, isCancelled)
            "glow" -> glow(src, w, h, k, detail, scale, isCancelled)
            "glitch" -> glitch(src, w, h, k, detail, scale, isCancelled)
            "sketch" -> sketch(src, w, h, k, detail, scale, isCancelled)
            "sepia" -> sepia(src, k)
            "threshold" -> threshold(src, amount)
            "posterize" -> posterize(src, amount)
            else -> src
        }
        if (isCancelled()) throw java.util.concurrent.CancellationException()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(out, 0, w, 0, 0, w, h) }
    }

    private fun a(c: Int) = c ushr 24
    private fun r(c: Int) = (c shr 16) and 255
    private fun g(c: Int) = (c shr 8) and 255
    private fun b(c: Int) = c and 255
    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Brightness (0..255) of a pixel as seen on a white background, so transparent areas read as white. */
    private fun lumaOnWhite(c: Int): Float {
        val al = a(c)
        val l = 0.299f * r(c) + 0.587f * g(c) + 0.114f * b(c)
        return (l * al + 255f * (255 - al)) / 255f
    }

    private fun check(cancel: () -> Boolean) { if (cancel()) throw java.util.concurrent.CancellationException() }

    // ---- Emboss ------------------------------------------------------------------------------------------
    private fun emboss(src: IntArray, w: Int, h: Int, k: Float, angle: Int, scale: Float, cancel: () -> Boolean): IntArray {
        val rad = Math.toRadians(angle.toDouble())
        val dist = max(1, (1.5f * scale).roundToInt())
        val dx = (cos(rad) * dist).roundToInt(); val dy = (sin(rad) * dist).roundToInt()
        val gain = 0.5f + k * 3.5f
        val out = IntArray(src.size)
        for (y in 0 until h) {
            if (y and 63 == 0) check(cancel)
            for (x in 0 until w) {
                val i = y * w + x
                val p = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                val q = src[(y - dy).coerceIn(0, h - 1) * w + (x - dx).coerceIn(0, w - 1)]
                val v = (128 + (lumaOnWhite(p) - lumaOnWhite(q)) * gain).roundToInt()
                val al = max(a(src[i]), max(a(p), a(q)))
                out[i] = argb(al, v, v, v)
            }
        }
        return out
    }

    // ---- Edge outline (Sobel) ----------------------------------------------------------------------------
    private fun outline(src: IntArray, w: Int, h: Int, k: Float, cutoff: Int, cancel: () -> Boolean): IntArray {
        val l = FloatArray(src.size) { lumaOnWhite(src[it]) }
        val gain = 0.5f + k * 3f
        val cut = cutoff.coerceIn(0, 100) * 1.5f
        val out = IntArray(src.size)
        for (y in 0 until h) {
            if (y and 63 == 0) check(cancel)
            val y0 = max(0, y - 1) * w; val y1 = y * w; val y2 = min(h - 1, y + 1) * w
            for (x in 0 until w) {
                val x0 = max(0, x - 1); val x2 = min(w - 1, x + 1)
                val gx = -l[y0 + x0] - 2 * l[y1 + x0] - l[y2 + x0] + l[y0 + x2] + 2 * l[y1 + x2] + l[y2 + x2]
                val gy = -l[y0 + x0] - 2 * l[y0 + x] - l[y0 + x2] + l[y2 + x0] + 2 * l[y2 + x] + l[y2 + x2]
                val m = (sqrt(gx * gx + gy * gy) * gain - cut).roundToInt().coerceIn(0, 255)
                out[y1 + x] = argb(m, 0, 0, 0)
            }
        }
        return out
    }

    // ---- Vignette ----------------------------------------------------------------------------------------
    private fun vignette(src: IntArray, w: Int, h: Int, k: Float, size: Int): IntArray {
        val inner = 0.15f + (size.coerceIn(1, 100) / 100f) * 0.7f // bigger size = bigger clear centre
        val cx = (w - 1) / 2f; val cy = (h - 1) / 2f
        val maxD = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        val out = IntArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)) / maxD
            val t = ((d - inner) / (1f - inner)).coerceIn(0f, 1f)
            val f = 1f - k * t * t
            val c = src[i]
            out[i] = argb(a(c), (r(c) * f).roundToInt(), (g(c) * f).roundToInt(), (b(c) * f).roundToInt())
        }
        return out
    }

    // ---- Noise -------------------------------------------------------------------------------------------
    private fun hash(x: Int, y: Int, ch: Int): Int {
        var n = x * 374761393 + y * 668265263 + ch * 1274126177
        n = (n xor (n ushr 13)) * 1274126177
        return (n xor (n ushr 16)) and 255
    }

    /** [colorful] 0 = grey grain, 100 = independent R/G/B grain. */
    private fun noise(src: IntArray, w: Int, h: Int, k: Float, colorful: Int, scale: Float): IntArray {
        val grain = max(1, (2 * scale).roundToInt())
        val amp = k * 110f
        val mix = colorful.coerceIn(0, 100) / 100f
        val out = IntArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val c = src[i]
            if (a(c) == 0) { out[i] = c; continue }
            val gx = x / grain; val gy = y / grain
            val grey = hash(gx, gy, 0) - 127.5f
            val nr = grey + (hash(gx, gy, 1) - 127.5f - grey) * mix
            val ng = grey + (hash(gx, gy, 2) - 127.5f - grey) * mix
            val nb = grey + (hash(gx, gy, 3) - 127.5f - grey) * mix
            out[i] = argb(a(c), r(c) + (nr / 127.5f * amp).roundToInt(), g(c) + (ng / 127.5f * amp).roundToInt(), b(c) + (nb / 127.5f * amp).roundToInt())
        }
        return out
    }

    // ---- Chromatic aberration ----------------------------------------------------------------------------
    private fun chromatic(src: IntArray, w: Int, h: Int, k: Float, angle: Int, scale: Float, cancel: () -> Boolean): IntArray {
        val shift = (1f + k * 24f) * scale
        val rad = Math.toRadians(angle.toDouble())
        val dx = (cos(rad) * shift).roundToInt(); val dy = (sin(rad) * shift).roundToInt()
        val out = IntArray(src.size)
        for (y in 0 until h) {
            if (y and 63 == 0) check(cancel)
            for (x in 0 until w) {
                val i = y * w + x
                val c = src[i]
                val pr = src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                val pb = src[(y - dy).coerceIn(0, h - 1) * w + (x - dx).coerceIn(0, w - 1)]
                val rr = if (a(pr) > 0) r(pr) else r(c)
                val bb = if (a(pb) > 0) b(pb) else b(c)
                out[i] = argb(max(a(c), max(a(pr), a(pb))), rr, g(c), bb)
            }
        }
        return out
    }

    // ---- Glow (bloom) ------------------------------------------------------------------------------------
    /** Sliding-window box blur of one channel. */
    private fun boxBlur(ch: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius < 1) return ch
        val tmp = IntArray(ch.size); val out = IntArray(ch.size)
        val size = radius * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            for (i in -radius..radius) sum += ch[row + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / size
                sum += ch[row + (x + radius + 1).coerceIn(0, w - 1)] - ch[row + (x - radius).coerceIn(0, w - 1)]
            }
        }
        for (x in 0 until w) {
            var sum = 0
            for (i in -radius..radius) sum += tmp[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = sum / size
                sum += tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x] - tmp[(y - radius).coerceIn(0, h - 1) * w + x]
            }
        }
        return out
    }

    private fun glow(src: IntArray, w: Int, h: Int, k: Float, radiusPct: Int, scale: Float, cancel: () -> Boolean): IntArray {
        val radius = max(1, ((2f + radiusPct.coerceIn(1, 100) / 100f * 28f) * scale).roundToInt())
        val n = src.size
        // Premultiplied, brightness-limited copy so only light areas bloom.
        val pr = IntArray(n); val pg = IntArray(n); val pb = IntArray(n); val pa = IntArray(n)
        for (i in 0 until n) {
            val c = src[i]; val al = a(c)
            val lum = (0.299f * r(c) + 0.587f * g(c) + 0.114f * b(c)) / 255f
            val keep = if (lum > 0.35f) 1f else lum / 0.35f * lum / 0.35f
            pr[i] = (r(c) * al / 255f * keep).toInt(); pg[i] = (g(c) * al / 255f * keep).toInt()
            pb[i] = (b(c) * al / 255f * keep).toInt(); pa[i] = (al * keep).toInt()
        }
        check(cancel)
        val br = boxBlur(boxBlur(pr, w, h, radius), w, h, radius); check(cancel)
        val bg = boxBlur(boxBlur(pg, w, h, radius), w, h, radius); check(cancel)
        val bb = boxBlur(boxBlur(pb, w, h, radius), w, h, radius); check(cancel)
        val ba = boxBlur(boxBlur(pa, w, h, radius), w, h, radius)
        val gain = k * 2.2f
        val out = IntArray(n)
        for (i in 0 until n) {
            val c = src[i]; val al = a(c)
            // Premultiplied "screen" of the glow over the layer.
            val glowA = min(255f, ba[i] * gain)
            val outA = al + glowA - al * glowA / 255f
            if (outA <= 0f) { out[i] = 0; continue }
            fun mix(base: Int, glowC: Int): Int {
                val bp = base * al / 255f; val gp = min(255f, glowC * gain)
                val p = bp + gp - bp * gp / 255f
                return (p * 255f / outA).roundToInt()
            }
            out[i] = argb(outA.roundToInt(), mix(r(c), br[i]), mix(g(c), bg[i]), mix(b(c), bb[i]))
        }
        return out
    }

    // ---- Motion glitch -----------------------------------------------------------------------------------
    /** Horizontal slices that jump sideways with a red/blue split. [density] 1..100 = how many slices are disturbed. */
    private fun glitch(src: IntArray, w: Int, h: Int, k: Float, density: Int, scale: Float, cancel: () -> Boolean): IntArray {
        val out = IntArray(src.size)
        val maxShift = (k * 0.3f * w).coerceAtLeast(2f)
        val split = max(1, (k * 14f * scale).roundToInt())
        val chance = density.coerceIn(1, 100) // percent of slices that glitch
        var y = 0; var band = 0
        while (y < h) {
            if (band and 15 == 0) check(cancel)
            val bandH = 2 + (hash(band, 7, 11) * (8f + 50f * scale) / 255f).roundToInt()
            val hit = hash(band, 3, 5) * 100 / 255 < chance
            var dx = 0
            if (hit) dx = ((hash(band, 1, 2) - 127.5f) / 127.5f * maxShift).roundToInt()
            val sp = if (hit) split else 0
            val yEnd = min(h, y + bandH)
            for (yy in y until yEnd) {
                val row = yy * w
                for (x in 0 until w) {
                    val c = src[row + (x - dx).coerceIn(0, w - 1)]
                    if (sp == 0) { out[row + x] = c; continue }
                    val pr = src[row + (x - dx + sp).coerceIn(0, w - 1)]
                    val pb = src[row + (x - dx - sp).coerceIn(0, w - 1)]
                    val rr = if (a(pr) > 0) r(pr) else r(c)
                    val bb = if (a(pb) > 0) b(pb) else b(c)
                    out[row + x] = argb(max(a(c), max(a(pr), a(pb))), rr, g(c), bb)
                }
            }
            y = yEnd; band++
        }
        return out
    }

    // ---- Pencil sketch -----------------------------------------------------------------------------------
    /** Classic colour-dodge sketch: grey, invert, blur, dodge. Ink is dark grey; works on transparent line art and photos. */
    private fun sketch(src: IntArray, w: Int, h: Int, k: Float, line: Int, scale: Float, cancel: () -> Boolean): IntArray {
        val n = src.size
        val gray = IntArray(n) { lumaOnWhite(src[it]).roundToInt().coerceIn(0, 255) }
        val inv = IntArray(n) { 255 - gray[it] }
        val radius = max(1, ((1.5f + line.coerceIn(1, 100) / 100f * 14f) * scale).roundToInt())
        check(cancel)
        val blurred = boxBlur(boxBlur(inv, w, h, radius), w, h, radius)
        check(cancel)
        val power = 1f + k * 3f
        val out = IntArray(n)
        for (i in 0 until n) {
            val dodge = min(255f, gray[i] * 255f / (256f - blurred[i]))
            val paper = (255.0 * Math.pow((dodge / 255f).toDouble(), power.toDouble())).toFloat() // 255 = blank paper, 0 = dark pencil
            val ink = 255f - paper
            val al = a(src[i])
            val lead = 40f
            val v = lead + (255f - lead) * (1f - ink / 255f) // ink colour from lead grey to paper white
            val shade = lead + (v - lead) * al / 255f       // transparent pixels keep a pure lead colour
            val c = shade.roundToInt()
            out[i] = argb(max(al, ink.roundToInt()), c, c, c)
        }
        return out
    }

    // ---- Colour ------------------------------------------------------------------------------------------
    private fun sepia(src: IntArray, k: Float): IntArray = IntArray(src.size) { i ->
        val c = src[i]; val rr = r(c); val gg = g(c); val bb = b(c)
        val sr = 0.393f * rr + 0.769f * gg + 0.189f * bb
        val sg = 0.349f * rr + 0.686f * gg + 0.168f * bb
        val sb = 0.272f * rr + 0.534f * gg + 0.131f * bb
        argb(a(c), (rr + (sr - rr) * k).roundToInt(), (gg + (sg - gg) * k).roundToInt(), (bb + (sb - bb) * k).roundToInt())
    }

    private fun threshold(src: IntArray, level: Int): IntArray {
        val t = level.coerceIn(1, 100) * 2.55f
        return IntArray(src.size) { i ->
            val c = src[i]
            val l = 0.299f * r(c) + 0.587f * g(c) + 0.114f * b(c)
            val v = if (l >= t) 255 else 0
            argb(a(c), v, v, v)
        }
    }

    /** [amount] 1..100 maps to 2..16 colour levels per channel. */
    private fun posterize(src: IntArray, amount: Int): IntArray {
        val levels = (2 + (amount.coerceIn(1, 100) - 1) * 14f / 99f).roundToInt().coerceIn(2, 16)
        val step = 255f / (levels - 1)
        fun q(v: Int) = ((v / step).roundToInt() * step).roundToInt()
        return IntArray(src.size) { i -> val c = src[i]; argb(a(c), q(r(c)), q(g(c)), q(b(c))) }
    }
}
