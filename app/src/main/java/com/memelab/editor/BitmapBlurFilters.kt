package com.memelab.editor

import android.graphics.Bitmap
import kotlin.math.*

/** Stage 11A raster blur filters. Always returns a new bitmap; never mutates the source. */
enum class BlurFilterType { GAUSSIAN, ZOOMING, MOVING, SPIN, LENS, MOSAIC, FROSTED_GLASS, UNSHARP_MASK }

object BitmapBlurFilters {
    /**
     * [scale] < 1 means [source] is a reduced-size draft of the real layer: pixel-based radii shrink with it so the
     * draft looks like the full-size result. [isCancelled] is polled so a superseded job stops early
     * (throws CancellationException).
     */
    fun apply(source: Bitmap, type: BlurFilterType, amount: Int, detail: Int = 50, angle: Int = 0,
              scale: Float = 1f, isCancelled: () -> Boolean = { false }): Bitmap {
        val strength = amount.coerceIn(1, 100) / 100f
        val w = source.width; val h = source.height
        val src = IntArray(w * h); source.getPixels(src, 0, w, 0, 0, w, h)
        val out = when (type) {
            BlurFilterType.GAUSSIAN -> gaussian(src, w, h, ((1.5f + strength * 18f) * scale).roundToInt())
            BlurFilterType.ZOOMING -> directional(src, w, h, strength, false, 0f, isCancelled)
            BlurFilterType.MOVING -> directional(src, w, h, strength, true, Math.toRadians(angle.toDouble()).toFloat(), isCancelled)
            BlurFilterType.SPIN -> spin(src, w, h, strength, isCancelled)
            BlurFilterType.LENS -> lens(src, w, h, strength, detail, scale)
            BlurFilterType.MOSAIC -> mosaic(src, w, h, strength, detail, scale)
            BlurFilterType.FROSTED_GLASS -> frostedGlass(src, w, h, strength, detail, scale)
            BlurFilterType.UNSHARP_MASK -> unsharpMask(src, w, h, strength, detail, scale)
        }
        if (isCancelled()) throw java.util.concurrent.CancellationException()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(out, 0, w, 0, 0, w, h) }
    }


    /** Unsharp Mask: subtracts a Gaussian low-frequency image, then adds the detail back. */
    private fun unsharpMask(src: IntArray, w: Int, h: Int, strength: Float, detail: Int, k: Float): IntArray {
        val radius = ((1 + ((detail.coerceIn(1, 100) - 1) * 19f / 99f)) * k).roundToInt().coerceIn(1, 160)
        val blurred = gaussian(src, w, h, radius)
        val out = IntArray(src.size)
        for (i in src.indices) {
            val original = src[i]
            val soft = blurred[i]
            fun sharpen(shift: Int): Int {
                val base = (original ushr shift) and 255
                val low = (soft ushr shift) and 255
                return (base + (base - low) * strength * 1.5f).roundToInt().coerceIn(0, 255)
            }
            out[i] = (((original ushr 24) and 255) shl 24) or
                (sharpen(16) shl 16) or (sharpen(8) shl 8) or sharpen(0)
        }
        return out
    }

    /** Lens blur: a soft-focus disc around the canvas centre, with blur increasing away from focus. */
    private fun lens(src: IntArray, w: Int, h: Int, strength: Float, detail: Int, k: Float): IntArray {
        val radius = ((2 + strength * 16f) * k).roundToInt().coerceIn(1, 160)
        val blurred = gaussian(src, w, h, radius)
        val out = IntArray(src.size)
        val cx = (w - 1) / 2f; val cy = (h - 1) / 2f
        val maxDist = hypot(cx, cy).coerceAtLeast(1f)
        val focusRadius = maxDist * (0.12f + detail.coerceIn(1, 100) / 100f * 0.55f)
        for (y in 0 until h) for (x in 0 until w) {
            val d = hypot(x - cx, y - cy)
            val t = ((d - focusRadius) / (maxDist - focusRadius).coerceAtLeast(1f)).coerceIn(0f, 1f) * (0.5f + strength * 0.5f)
            val i = y * w + x
            out[i] = blend(src[i], blurred[i], t)
        }
        return out
    }

    /** Pixelates into square cells; detail controls cell size. */
    private fun mosaic(src: IntArray, w: Int, h: Int, strength: Float, detail: Int, k: Float): IntArray {
        val cell = ((2 + (detail.coerceIn(1, 100) * 0.45f) + strength * 10f) * k).roundToInt().coerceIn(2, 400)
        val out = src.copyOf()
        var by = 0
        while (by < h) {
            var bx = 0
            while (bx < w) {
                val right = min(w, bx + cell); val bottom = min(h, by + cell)
                var a = 0L; var r = 0L; var g = 0L; var b = 0L; var n = 0
                for (y in by until bottom) for (x in bx until right) {
                    val c = src[y * w + x]; a += c ushr 24; r += (c ushr 16) and 255; g += (c ushr 8) and 255; b += c and 255; n++
                }
                val avg = ((a / n).toInt() shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
                for (y in by until bottom) for (x in bx until right) {
                    val i = y * w + x; out[i] = blend(src[i], avg, strength)
                }
                bx += cell
            }
            by += cell
        }
        return out
    }

    /** Frosted glass: deterministic fine displacement followed by a soft blur. */
    private fun frostedGlass(src: IntArray, w: Int, h: Int, strength: Float, detail: Int, k: Float): IntArray {
        val displaced = IntArray(src.size)
        val amplitude = ((1 + detail.coerceIn(1, 100) / 18f * strength) * k).roundToInt().coerceIn(1, 60)
        for (y in 0 until h) for (x in 0 until w) {
            val hash = (x * 73856093) xor (y * 19349663)
            val dx = ((hash ushr 1) % (amplitude * 2 + 1)) - amplitude
            val dy = ((hash ushr 7) % (amplitude * 2 + 1)) - amplitude
            displaced[y * w + x] = sample(src, w, h, (x + dx).toFloat(), (y + dy).toFloat())
        }
        val softened = gaussian(displaced, w, h, ((1 + strength * 5f) * k).roundToInt())
        val out = IntArray(src.size)
        for (i in out.indices) out[i] = blend(src[i], softened[i], strength)
        return out
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        fun c(shift: Int) = ((((a ushr shift) and 255) * (1f - f) + ((b ushr shift) and 255) * f).roundToInt().coerceIn(0, 255))
        return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    private fun gaussian(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val r = radius.coerceIn(1, 160); val tmp = IntArray(src.size); val out = IntArray(src.size)
        boxPass(src, tmp, w, h, r, true); boxPass(tmp, out, w, h, r, false); return out
    }
    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val outer = if (horizontal) h else w; val inner = if (horizontal) w else h
        for (o in 0 until outer) {
            var aa=0L; var rr=0L; var gg=0L; var bb=0L
            for (i in -r..r) { val q = src[index(i.coerceIn(0,inner-1),o,horizontal,w)]; aa += q ushr 24; rr += (q ushr 16) and 255; gg += (q ushr 8) and 255; bb += q and 255 }
            val n = 2*r+1
            for (i in 0 until inner) {
                dst[index(i,o,horizontal,w)] = ((aa/n).toInt().coerceIn(0,255) shl 24) or ((rr/n).toInt().coerceIn(0,255) shl 16) or ((gg/n).toInt().coerceIn(0,255) shl 8) or (bb/n).toInt().coerceIn(0,255)
                val remove = src[index((i-r).coerceIn(0,inner-1),o,horizontal,w)]; val add = src[index((i+r+1).coerceIn(0,inner-1),o,horizontal,w)]
                aa += (add ushr 24) - (remove ushr 24); rr += ((add ushr 16) and 255) - ((remove ushr 16) and 255); gg += ((add ushr 8) and 255) - ((remove ushr 8) and 255); bb += (add and 255) - (remove and 255)
            }
        }
    }
    private fun index(i:Int,o:Int,h:Boolean,w:Int) = if(h) o*w+i else i*w+o

    /** Runs [body] for every row, split across the available cores (rows write disjoint output ranges). */
    private fun parallelRows(h: Int, body: (Int) -> Unit) {
        val n = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        if (n == 1 || h < 64) { for (y in 0 until h) body(y); return }
        val next = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = Array(n) { Thread { while (true) { val y = next.getAndIncrement(); if (y >= h) break; body(y) } } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
    }

    private fun directional(src:IntArray,w:Int,h:Int,s:Float,moving:Boolean,angleRad:Float,cancelled:()->Boolean):IntArray {
        val out=IntArray(src.size); val cx=(w-1)/2f; val cy=(h-1)/2f
        val samples= (4+s*20).roundToInt(); val distance= (min(w,h)*0.18f*s).coerceAtLeast(1f)
        val dirX = cos(angleRad); val dirY = sin(angleRad)
        parallelRows(h) { y ->
            if (cancelled()) return@parallelRows
            for(x in 0 until w) {
                var a=0f; var r=0f; var g=0f; var b=0f; var n=0
                for(k in 0 until samples) { val t=if(samples==1) 0f else k/(samples-1f)-0.5f
                    val sx: Float = if (moving) x.toFloat() + t * distance * dirX else cx + (x - cx) * (1f - t * 0.32f * s)
                    val sy: Float = if (moving) y.toFloat() + t * distance * dirY else cy + (y - cy) * (1f - t * 0.32f * s)
                    val c = sample(src, w, h, sx, sy)
                    a += ((c ushr 24) and 255).toFloat()
                    r += ((c ushr 16) and 255).toFloat()
                    g += ((c ushr 8) and 255).toFloat()
                    b += (c and 255).toFloat()
                    n++
                }
                out[y*w+x]=pack(a/n.toFloat(),r/n.toFloat(),g/n.toFloat(),b/n.toFloat())
            }
        }
        return out
    }
    private fun spin(src:IntArray,w:Int,h:Int,s:Float,cancelled:()->Boolean):IntArray {
        val out=IntArray(src.size); val cx=(w-1)/2f; val cy=(h-1)/2f; val samples=(5+s*22).roundToInt(); val maxAngle=0.32f*s
        parallelRows(h) { y ->
            if (cancelled()) return@parallelRows
            for(x in 0 until w) { val dx=x-cx; val dy=y-cy; var a=0f;var r=0f;var g=0f;var b=0f
                for(k in 0 until samples) { val t=k/(samples-1f)-0.5f; val angle=t*maxAngle; val cs=cos(angle);val sn=sin(angle); val sx=cx+dx*cs-dy*sn;val sy=cy+dx*sn+dy*cs; val c=sample(src,w,h,sx,sy); a += ((c ushr 24) and 255).toFloat(); r += ((c ushr 16) and 255).toFloat(); g += ((c ushr 8) and 255).toFloat(); b += (c and 255).toFloat() }
                out[y*w+x]=pack(a/samples,r/samples,g/samples,b/samples)
            }
        }
        return out
    }
    private fun sample(p:IntArray,w:Int,h:Int,x:Float,y:Float):Int {
        val xx=x.coerceIn(0f,(w-1).toFloat());val yy=y.coerceIn(0f,(h-1).toFloat())
        val x0=xx.toInt();val y0=yy.toInt();val x1=min(w-1,x0+1);val y1=min(h-1,y0+1)
        val fx=xx-x0;val fy=yy-y0
        val c00=p[y0*w+x0];val c01=p[y0*w+x1];val c10=p[y1*w+x0];val c11=p[y1*w+x1]
        val w00=(1-fx)*(1-fy);val w01=fx*(1-fy);val w10=(1-fx)*fy;val w11=fx*fy
        // Unrolled per channel: no per-sample array allocation (this used to freeze the UI thread).
        val a=(((c00 ushr 24) and 255)*w00+((c01 ushr 24) and 255)*w01+((c10 ushr 24) and 255)*w10+((c11 ushr 24) and 255)*w11+0.5f).toInt().coerceIn(0,255)
        val r=(((c00 ushr 16) and 255)*w00+((c01 ushr 16) and 255)*w01+((c10 ushr 16) and 255)*w10+((c11 ushr 16) and 255)*w11+0.5f).toInt().coerceIn(0,255)
        val g=(((c00 ushr 8) and 255)*w00+((c01 ushr 8) and 255)*w01+((c10 ushr 8) and 255)*w10+((c11 ushr 8) and 255)*w11+0.5f).toInt().coerceIn(0,255)
        val b=((c00 and 255)*w00+(c01 and 255)*w01+(c10 and 255)*w10+(c11 and 255)*w11+0.5f).toInt().coerceIn(0,255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    private fun pack(a:Float,r:Float,g:Float,b:Float)= (a.roundToInt().coerceIn(0,255) shl 24) or (r.roundToInt().coerceIn(0,255) shl 16) or (g.roundToInt().coerceIn(0,255) shl 8) or b.roundToInt().coerceIn(0,255)
}
