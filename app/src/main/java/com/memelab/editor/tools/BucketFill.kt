package com.memelab.editor.tools

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max

/**
 * Flood-fill engine for the Bucket Fill tool. Pure pixel math, no Android views, so it can be reasoned about (and ported
 * for testing) on its own.
 *
 * Two steps:
 *  1. [findRegion]: scanline flood fill from the tapped pixel over every connected pixel whose colour is within
 *     [tolerance] of the tapped pixel. Compared channel by channel including alpha, so on a transparent line-art layer
 *     "empty" pixels match each other and any pixel with ink in it (even soft anti-aliased edge pixels) is a barrier.
 *  2. Grow: the region is then expanded by [growPx] pixels, but ONLY into barrier (ink) pixels. The colour therefore tucks
 *     under the outline so no light fringe shows, and it can never leak across a thin line into the neighbouring region.
 */
internal object BucketFill {

    class Region(
        /** 0 = outside, non-zero = filled. Row-major, size w*h. */
        val mask: ByteArray,
        val w: Int,
        val h: Int,
        val left: Int, val top: Int, val right: Int, val bottom: Int,   // inclusive bounds
        val pixelCount: Int
    )

    /** [pixels] is ARGB (non-premultiplied, as from Bitmap.getPixels). Returns null when the seed is outside the image. */
    fun findRegion(
        pixels: IntArray, w: Int, h: Int, seedX: Int, seedY: Int,
        tolerance: Int, growPx: Int,
        boundary: String = "Color", gapRecognitionPx: Int = 0,
        unpaintedRecognition: Boolean = false
    ): Region? {
        if (w <= 0 || h <= 0 || pixels.size < w * h) return null
        if (seedX !in 0 until w || seedY !in 0 until h) return null

        val seed = pixels[seedY * w + seedX]
        val sa = seed ushr 24; val sr = (seed shr 16) and 0xFF; val sg = (seed shr 8) and 0xFF; val sb = seed and 0xFF
        val colorBoundary = boundary.equals("Color", ignoreCase = true)
        fun matches(c: Int): Boolean {
            val a = c ushr 24
            if (unpaintedRecognition && sa == 0) return a == 0
            return if (colorBoundary) {
                // Color boundary compares RGB while treating fully transparent pixels as one
                // unpainted region; opacity boundary compares alpha only.
                abs(((c shr 16) and 0xFF) - sr) <= tolerance &&
                    abs(((c shr 8) and 0xFF) - sg) <= tolerance &&
                    abs((c and 0xFF) - sb) <= tolerance
            } else abs(a - sa) <= tolerance
        }

        // Optional gap recognition closes small breaks in the non-matching boundary before
        // flooding. A short gap in an outline is bridged, but the original sampled pixels are
        // still used for color/opacity matching.
        val blocked = BooleanArray(w * h) { !matches(pixels[it]) }
        val gap = gapRecognitionPx.coerceIn(0, MAX_GAP)
        if (gap > 0) closeSmallBoundaryGaps(blocked, w, h, gap)
        fun isFillable(index: Int): Boolean = !blocked[index]

        val mask = ByteArray(w * h)
        var stack = IntArray(1024)
        var sp = 0
        fun push(v: Int) {
            if (sp == stack.size) stack = stack.copyOf(stack.size * 2)
            stack[sp++] = v
        }

        var minX = seedX; var maxX = seedX; var minY = seedY; var maxY = seedY
        var count = 0
        push(seedY * w + seedX)
        while (sp > 0) {
            val p = stack[--sp]
            val y = p / w
            val x = p - y * w
            val row = y * w
            if (mask[p].toInt() != 0 || !isFillable(p)) continue

            var l = x
            while (l > 0 && mask[row + l - 1].toInt() == 0 && isFillable(row + l - 1)) l--
            var r = x
            while (r < w - 1 && mask[row + r + 1].toInt() == 0 && isFillable(row + r + 1)) r++
            for (i in l..r) mask[row + i] = 1
            count += r - l + 1
            if (l < minX) minX = l
            if (r > maxX) maxX = r
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            for (ny in intArrayOf(y - 1, y + 1)) {
                if (ny < 0 || ny >= h) continue
                val nrow = ny * w
                var inSpan = false
                for (i in l..r) {
                    val q = nrow + i
                    if (mask[q].toInt() == 0 && isFillable(q)) {
                        if (!inSpan) { push(q); inSpan = true }
                    } else {
                        inSpan = false
                    }
                }
            }
        }

        // Positive expansion grows into the outline; negative expansion erodes the filled region.
        if (growPx < 0) {
            val shrink = (-growPx).coerceIn(0, MAX_GROW)
            repeat(shrink) {
                var remove = IntArray(1024); var removeCount = 0
                for (y in minY..maxY) for (x in minX..maxX) {
                    val p = y * w + x
                    if (mask[p].toInt() == 0) continue
                    if (x == 0 || y == 0 || x == w - 1 || y == h - 1 ||
                        mask[p - 1].toInt() == 0 || mask[p + 1].toInt() == 0 ||
                        mask[p - w].toInt() == 0 || mask[p + w].toInt() == 0) {
                        if (removeCount == remove.size) remove = remove.copyOf(remove.size * 2)
                        remove[removeCount++] = p
                    }
                }
                if (removeCount == 0) return@repeat
                for (i in 0 until removeCount) mask[remove[i]] = 0
            }
            var l = w; var t = h; var r = -1; var b = -1; var n = 0
            for (y in 0 until h) for (x in 0 until w) if (mask[y*w+x].toInt() != 0) { l=minOf(l,x);t=minOf(t,y);r=maxOf(r,x);b=maxOf(b,y);n++ }
            if (n == 0) return null
            return Region(mask,w,h,l,t,r,b,n)
        }
        // Grow into barrier pixels only, one ring per pass (4-neighbourhood, so lines grow evenly).
        var gl = minX; var gt = minY; var gr = maxX; var gb = maxY
        val passes = growPx.coerceIn(0, MAX_GROW)
        for (pass in 0 until passes) {
            val x0 = max(gl - 1, 0); val x1 = minOf(gr + 1, w - 1)
            val y0 = max(gt - 1, 0); val y1 = minOf(gb + 1, h - 1)
            var added = 0
            for (y in y0..y1) {
                val row = y * w
                for (x in x0..x1) {
                    val p = row + x
                    if (mask[p].toInt() != 0 || isFillable(p)) continue
                    val touches =
                        (x > 0 && mask[p - 1].toInt() == 1) ||
                            (x < w - 1 && mask[p + 1].toInt() == 1) ||
                            (y > 0 && mask[p - w].toInt() == 1) ||
                            (y < h - 1 && mask[p + w].toInt() == 1)
                    if (touches) {
                        mask[p] = 2          // 2 = added in this pass; promoted below so a pass grows by exactly 1px
                        added++
                    }
                }
            }
            if (added == 0) break
            for (y in y0..y1) {
                val row = y * w
                for (x in x0..x1) if (mask[row + x].toInt() == 2) mask[row + x] = 1
            }
            count += added
            gl = x0; gt = y0; gr = x1; gb = y1
        }
        return Region(mask, w, h, gl, gt, gr, gb, count)
    }

    /** Paints [region] into [dest] (same size as the region) with [color] at [alpha] 0..255. Replaces pixels, no blending. */
    fun paint(dest: Bitmap, region: Region, color: Int, alpha: Int, coverage: ByteArray? = null, erase: Boolean = false, underExistingPixels: Boolean = false, preserveAlpha: Boolean = false) {
        if (dest.width != region.w || dest.height != region.h) return
        val bw = region.right - region.left + 1
        val bh = region.bottom - region.top + 1
        if (bw <= 0 || bh <= 0) return
        val a = alpha.coerceIn(0, 255)
        val buf = IntArray(bw * bh)
        dest.getPixels(buf, 0, bw, region.left, region.top, bw, bh)
        for (y in 0 until bh) {
            val mrow = (region.top + y) * region.w + region.left
            val brow = y * bw
            for (x in 0 until bw) {
                val pos = mrow + x
                if (region.mask[pos].toInt() == 0) continue
                val cov = coverage?.get(pos)?.toInt()?.and(255) ?: 255
                if (cov == 0) continue
                val old = buf[brow + x]
                val oldA = old ushr 24
                if (preserveAlpha && oldA == 0) continue
                // Alpha Lock protects the destination alpha. An eraser cannot change a
                // locked alpha channel, so it intentionally has no effect in this mode.
                if (erase) {
                    if (preserveAlpha) continue
                    val outA = oldA * (255 - cov) / 255
                    buf[brow + x] = (old and 0x00FFFFFF) or (outA shl 24)
                    continue
                }
                val srcA = a * cov / 255
                if (srcA == 0) continue
                val cr = (color shr 16) and 255
                val cg = (color shr 8) and 255
                val cb = color and 255
                val or = (old shr 16) and 255
                val og = (old shr 8) and 255
                val ob = old and 255
                if (preserveAlpha) {
                    // Blend RGB over the existing pixel, but retain its exact alpha.
                    val inv = 255 - srcA
                    val r = (cr * srcA + or * inv) / 255
                    val g = (cg * srcA + og * inv) / 255
                    val b = (cb * srcA + ob * inv) / 255
                    buf[brow + x] = (oldA shl 24) or (r shl 16) or (g shl 8) or b
                } else if (underExistingPixels) {
                    // Put the fill underneath existing destination pixels (old over fill).
                    val outA = oldA + srcA * (255 - oldA) / 255
                    if (outA > 0) {
                        val behind = srcA * (255 - oldA) / 255
                        val r = (or * oldA + cr * behind) / outA
                        val g = (og * oldA + cg * behind) / outA
                        val b = (ob * oldA + cb * behind) / outA
                        buf[brow + x] = (outA shl 24) or (r shl 16) or (g shl 8) or b
                    }
                } else {
                    // Standard bucket fill replaces pixels in the selected region.
                    buf[brow + x] = (srcA shl 24) or (color and 0x00FFFFFF)
                }
            }
        }
        dest.setPixels(buf, 0, bw, region.left, region.top, bw, bh)
    }

    class HintSeed(val x: Int, val y: Int, val color: Int)
    class HintScan(val seeds: List<HintSeed>, val rejected: Int)

    /**
     * Finds the coloured dots on a "Color Hints" layer. Each 8-connected blob of pixels with alpha >= [minAlpha] is one dot;
     * its colour is the alpha-weighted average, its seed is the dot pixel nearest the blob's centre that is NOT on ink in
     * [lineArt] (a dot drawn entirely on a line cannot say which region it means, so it is counted in `rejected`).
     * Blobs smaller than [minPixels] are noise and ignored. Result order is reading order (top to bottom, left to right).
     */
    fun findHintSeeds(
        hints: IntArray, lineArt: IntArray, w: Int, h: Int,
        minAlpha: Int = 128, inkAlpha: Int = 128, minPixels: Int = 4
    ): HintScan {
        val n = w * h
        if (hints.size < n || lineArt.size < n) return HintScan(emptyList(), 0)
        val seen = BooleanArray(n)
        var stack = IntArray(256)
        val seeds = ArrayList<HintSeed>()
        var rejected = 0
        for (start in 0 until n) {
            if (seen[start] || (hints[start] ushr 24) < minAlpha) continue
            var members = IntArray(64)
            var count = 0
            var sp = 0
            stack[sp++] = start; seen[start] = true
            var sumX = 0L; var sumY = 0L
            var wr = 0L; var wg = 0L; var wb = 0L; var wa = 0L
            while (sp > 0) {
                val p = stack[--sp]
                if (count == members.size) members = members.copyOf(count * 2)
                members[count++] = p
                val y = p / w; val x = p - y * w
                sumX += x; sumY += y
                val c = hints[p]; val a = (c ushr 24).toLong()
                wr += ((c shr 16) and 0xFF) * a; wg += ((c shr 8) and 0xFF) * a; wb += (c and 0xFF) * a; wa += a
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (seen[q] || (hints[q] ushr 24) < minAlpha) continue
                    seen[q] = true
                    if (sp == stack.size) stack = stack.copyOf(stack.size * 2)
                    stack[sp++] = q
                }
            }
            if (count < minPixels) continue
            val cx = sumX.toDouble() / count; val cy = sumY.toDouble() / count
            var best = -1; var bestD = Double.MAX_VALUE
            for (i in 0 until count) {
                val p = members[i]
                if ((lineArt[p] ushr 24) >= inkAlpha) continue
                val y = p / w; val x = p - y * w
                val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
                if (d < bestD) { bestD = d; best = p }
            }
            if (best < 0 || wa == 0L) { rejected++; continue }
            val color = (0xFF shl 24) or ((wr / wa).toInt() shl 16) or ((wg / wa).toInt() shl 8) or (wb / wa).toInt()
            seeds.add(HintSeed(best % w, best / w, color))
        }
        return HintScan(seeds, rejected)
    }

    private fun closeSmallBoundaryGaps(blocked: BooleanArray, w: Int, h: Int, radius: Int) {
        // Morphological closing (dilate then erode), separable for predictable cost.
        val temp = BooleanArray(blocked.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = false
            for (dx in -radius..radius) { val xx=x+dx; if (xx in 0 until w && blocked[y*w+xx]) { v=true; break } }
            temp[y*w+x]=v
        }
        val dilated = BooleanArray(blocked.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = false
            for (dy in -radius..radius) { val yy=y+dy; if (yy in 0 until h && temp[yy*w+x]) { v=true; break } }
            dilated[y*w+x]=v
        }
        val erodedH = BooleanArray(blocked.size)
        for (y in 0 until h) for (x in 0 until w) {
            var v = true
            for (dx in -radius..radius) { val xx=x+dx; if (xx !in 0 until w || !dilated[y*w+xx]) { v=false; break } }
            erodedH[y*w+x]=v
        }
        for (y in 0 until h) for (x in 0 until w) {
            var v = true
            for (dy in -radius..radius) { val yy=y+dy; if (yy !in 0 until h || !erodedH[yy*w+x]) { v=false; break } }
            blocked[y*w+x]=v
        }
    }

    const val MAX_GROW = 8
    const val MAX_GAP = 4
}
