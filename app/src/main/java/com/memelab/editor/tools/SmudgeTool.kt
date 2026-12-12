package com.memelab.editor.tools

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Smudge tool settings.
 *
 * [size]     brush diameter in view pixels (same units as Brush / Eraser size).
 * [strength] 1..100. How far the picked-up pixels are dragged before they run out.
 *            100 drags the same colour indefinitely (a "wet paint" smear); low values
 *            give a short, subtle push that quickly picks up the colours it passes over.
 * [hardness] 0..100. 100 = crisp edge, 0 = the smudge fades out smoothly from the centre.
 */
enum class SmudgeTexture { SOLID, CANVAS, DIAGONAL, CROSSHATCH, DOTS, GRAIN }

data class SmudgeSettings(
    val size: Float = 36f,
    val strength: Int = 60,
    val hardness: Int = 50,
    val brushOpacity: Int = 100,
    val texture: SmudgeTexture = SmudgeTexture.SOLID,
    val textureOpacity: Int = 100,
    val textureScale: Int = 100,
    val textureAngle: Int = 0,
    val textureMovement: Boolean = false,
    val textureAntialias: Boolean = true,
    val textureInverted: Boolean = false,
    /** 0 = ignore stylus pressure; 100 = full pressure response. */
    val pressureSensitivity: Int = 65,
    /** 0 = speed independent; 100 = fast strokes retain more picked-up paint. */
    val speedSensitivity: Int = 55
) {
    fun sanitized(): SmudgeSettings = copy(
        size = size.coerceIn(2f, 200f),
        strength = strength.coerceIn(1, 100),
        hardness = hardness.coerceIn(0, 100),
        brushOpacity = brushOpacity.coerceIn(1, 100),
        textureOpacity = textureOpacity.coerceIn(0, 100),
        textureScale = textureScale.coerceIn(10, 400),
        textureAngle = textureAngle.coerceIn(0, 359),
        pressureSensitivity = pressureSensitivity.coerceIn(0, 100),
        speedSensitivity = speedSensitivity.coerceIn(0, 100)
    )
}

/**
 * Real pixel smudging.
 *
 * This is a finger-painting engine, not a blur and not a paint overlay. The brush
 * carries a small bitmap of the pixels it picked up ("the paint on the finger"). Every
 * stamp along the drag
 *
 *   1. blends the carried pixels INTO the layer through a soft round mask, and
 *   2. re-loads the finger with what is now under it (more of it the lower the strength),
 *
 * so colours are genuinely dragged across the photo in the direction of the stroke,
 * the way a finger drags wet paint. The layer's own bitmap is edited in place; undo is
 * handled by the editor's normal snapshot history.
 *
 * Quality notes:
 *  - The carried pixels are stored in premultiplied float RGBA, so smudging across
 *    transparent / semi-transparent edges never produces dark or white fringes.
 *  - The carried bitmap is sampled bilinearly at the exact fractional stamp position, so
 *    slow drags stay perfectly smooth (no stair-stepping from rounding stamps to pixels).
 *  - Stamps are spaced by a fixed fraction of the brush radius and the per-stamp amounts
 *    are derived from that spacing, so the Strength slider feels the same at every brush
 *    size and drag speed.
 *  - [scaleX]/[scaleY] are bitmap pixels per view pixel. Brush size is in view pixels, so
 *    the brush is the same size on screen on any layer regardless of its resolution, and
 *    on a stretched layer it still looks round on screen.
 */
internal class SmudgeStroker(
    private val bitmap: Bitmap,
    settings: SmudgeSettings,
    scaleX: Float,
    scaleY: Float,
    private val selectionMask: ByteArray? = null
) : PixelStroker {
    private val bw = bitmap.width
    private val bh = bitmap.height

    private val radiusView = settings.size.coerceIn(2f, 400f) / 2f
    private val rx = max(1.25f, radiusView * scaleX)
    private val ry = max(1.25f, radiusView * scaleY)

    private val strength = settings.strength.coerceIn(1, 100) / 100f
    private val hardness = settings.hardness.coerceIn(0, 100) / 100f
    private val brushOpacity = settings.brushOpacity.coerceIn(1, 100) / 100f
    private val texture = settings.texture
    private val textureOpacity = settings.textureOpacity.coerceIn(0, 100) / 100f
    private val textureScale = settings.textureScale.coerceIn(10, 400) / 100f
    private val textureAngle = Math.toRadians(settings.textureAngle.toDouble())
    private val textureMovement = settings.textureMovement
    private val textureAntialias = settings.textureAntialias
    private val textureInverted = settings.textureInverted
    private val texCos = kotlin.math.cos(textureAngle).toFloat()
    private val texSin = kotlin.math.sin(textureAngle).toFloat()
    private val pressureSensitivity = settings.pressureSensitivity.coerceIn(0, 100) / 100f
    private val speedSensitivity = settings.speedSensitivity.coerceIn(0, 100) / 100f

    // Carried pixel grid ("the finger"), premultiplied RGBA floats in 0..255.
    private val cw = ceil(2f * rx).toInt() + 2
    private val ch = ceil(2f * ry).toInt() + 2
    private val carried = FloatArray(cw * ch * 4)

    // Soft round mask, indexed by squared normalised distance (no sqrt per pixel).
    private val lut = FloatArray(LUT_SIZE + 1)

    // Per-stamp amounts, derived from the spacing so Strength is spacing-independent.
    private val blendPerStamp: Float
    private val pickupPerStamp: Float

    // Big brushes are stamped less densely (0.12 radii up to 0.20): the per-stamp amounts below are derived
    // from this spacing, so the Strength slider still feels the same, but CPU use drops by up to ~40%.
    private val spacing: Float = 0.12f + ((min(rx, ry) - 24f).coerceIn(0f, 96f) / 96f) * 0.08f

    private var scratchIn = IntArray(0)
    private var scratchOut = IntArray(0)

    private var lastX = 0f
    private var lastY = 0f
    private var started = false
    private var currentPressure = 1f
    private var currentSpeed = 0f

    /** True once at least one stamp actually changed a pixel. */
    var changed = false
        private set

    /** Drop large temporary buffers at the end of a gesture; the layer bitmap is owned by the editor. */
    override fun dispose() {
        java.util.Arrays.fill(carried, 0f)
        scratchIn = IntArray(0)
        scratchOut = IntArray(0)
        started = false
    }

    init {
        // Edge feather is never thinner than ~1.2px so even a "100% hard" brush has an
        // anti-aliased rim instead of a jagged one.
        val minR = min(rx, ry)
        val hardEdge = min(hardness, 1f - 1.2f / minR).coerceIn(0f, 0.999f)
        for (i in 0..LUT_SIZE) {
            val d = sqrt(i / LUT_SIZE.toFloat())
            lut[i] = when {
                d <= hardEdge -> 1f
                d >= 1f -> 0f
                else -> {
                    val t = 1f - (d - hardEdge) / (1f - hardEdge)
                    t * t * (3f - 2f * t)
                }
            }
        }

        // One stamp every SPACING radii. "k" expresses that spacing relative to a
        // reference of half a radius, so the visual result is stable if it is retuned.
        val k = spacing / 0.5f
        blendPerStamp = (if (strength >= 0.999f) 1f else 1f - (1f - strength).pow(k)) * brushOpacity
        pickupPerStamp = if (strength >= 0.999f) 0f else 1f - strength.pow(k)
    }

    // ---- public API ---------------------------------------------------------

    /** Pick up the pixels under the finger. Nothing is modified yet. */
    override fun begin(x: Float, y: Float) = begin(x, y, 1f)

    override fun begin(x: Float, y: Float, pressure: Float) {
        lastX = x
        lastY = y
        currentPressure = pressure.coerceIn(0f, 1f)
        currentSpeed = 0f
        started = true
        loadCarriedFrom(x, y)
    }

    /** Drag the finger from the previous position to ([x], [y]). */
    override fun hasChanged(): Boolean = changed

    override fun dragTo(x: Float, y: Float) = dragTo(x, y, currentPressure, 0f)

    override fun dragTo(x: Float, y: Float, pressure: Float, speed: Float) {
        if (!started) {
            begin(x, y, pressure)
            return
        }
        currentPressure = pressure.coerceIn(0f, 1f)
        currentSpeed = speed.coerceIn(0f, 1f)

        val dx = x - lastX
        val dy = y - lastY
        // Distance measured in brush radii so the spacing is right on stretched layers too.
        val dist = hypot(dx / rx, dy / ry)
        if (dist < 1e-4f) return

        // Never emit an unbounded number of stamps for one very fast flick.
        val step = max(spacing, dist / MAX_STAMPS_PER_SEGMENT)
        val n = max(1, (dist / step).toInt())

        for (i in 1..n) {
            val t = i / n.toFloat()
            stamp(lastX + dx * t, lastY + dy * t)
        }

        lastX = x
        lastY = y
    }

    // ---- engine -------------------------------------------------------------

    private fun loadCarriedFrom(cx: Float, cy: Float) {
        val originX = cx - cw * 0.5f
        val originY = cy - ch * 0.5f

        val x0 = floor(originX).toInt().coerceIn(0, bw)
        val y0 = floor(originY).toInt().coerceIn(0, bh)
        val x1 = ceil(originX + cw).toInt().coerceIn(0, bw)
        val y1 = ceil(originY + ch).toInt().coerceIn(0, bh)
        val w = x1 - x0
        val h = y1 - y0

        java.util.Arrays.fill(carried, 0f)
        if (w <= 0 || h <= 0) return

        ensureScratch(w * h)
        bitmap.getPixels(scratchIn, 0, w, x0, y0, w, h)

        for (j in 0 until ch) {
            val wy = floor(originY + j + 0.5f).toInt()
            if (wy < y0 || wy >= y1) continue
            for (i in 0 until cw) {
                val wx = floor(originX + i + 0.5f).toInt()
                if (wx < x0 || wx >= x1) continue
                val o = (j * cw + i) * 4
                if (selectionAlpha(wx, wy) <= 0f) continue
                val p = scratchIn[(wy - y0) * w + (wx - x0)]
                val a = (p ushr 24) and 0xFF
                val af = a / 255f
                carried[o] = ((p shr 16) and 0xFF) * af
                carried[o + 1] = ((p shr 8) and 0xFF) * af
                carried[o + 2] = (p and 0xFF) * af
                carried[o + 3] = a.toFloat()
            }
        }
    }

    private fun ensureScratch(n: Int) {
        if (scratchIn.size < n) {
            scratchIn = IntArray(n)
            scratchOut = IntArray(n)
        }
    }

    private fun stamp(cx: Float, cy: Float) {
        val x0 = floor(cx - rx).toInt().coerceIn(0, bw)
        val y0 = floor(cy - ry).toInt().coerceIn(0, bh)
        val x1 = ceil(cx + rx).toInt().coerceIn(0, bw)
        val y1 = ceil(cy + ry).toInt().coerceIn(0, bh)
        val w = x1 - x0
        val h = y1 - y0

        if (w <= 0 || h <= 0) {
            // Finger is fully off the layer: it just keeps its paint.
            return
        }

        ensureScratch(w * h)
        val src = scratchIn
        val dst = scratchOut
        bitmap.getPixels(src, 0, w, x0, y0, w, h)
        System.arraycopy(src, 0, dst, 0, w * h)

        val invRx2 = 1f / (rx * rx)
        val invRy2 = 1f / (ry * ry)
        val lutMax = LUT_SIZE.toFloat()
        // Pressure controls how firmly the finger deposits its carried pixels.
        // Speed controls paint retention: fast strokes keep more paint on the finger,
        // producing longer, more directional smears without changing stamp spacing.
        val pressureFactor = (1f - pressureSensitivity) + pressureSensitivity * currentPressure
        val speedFactor = currentSpeed * speedSensitivity
        val blend = (blendPerStamp * pressureFactor * (1f + speedFactor * 0.30f)).coerceIn(0f, 1f)

        // Pass A: lay the carried pixels onto the layer.
        if (blend > 0f) {
            for (py in y0 until y1) {
                val ddy = py + 0.5f - cy
                val dy2 = ddy * ddy * invRy2
                if (dy2 >= 1f) continue
                val v = ddy + ch * 0.5f - 0.5f
                val vj = floor(v).toInt()
                val fv = v - vj
                val row = (py - y0) * w

                for (px in x0 until x1) {
                    val selectionWeight = selectionAlpha(px, py)
                    if (selectionWeight <= 0f) continue
                    val ddx = px + 0.5f - cx
                    val d2 = ddx * ddx * invRx2 + dy2
                    if (d2 >= 1f) continue
                    val m = lut[(d2 * lutMax).toInt()] * textureCoverage(px, py, cx, cy)
                    if (m <= 0.002f) continue

                    val u = ddx + cw * 0.5f - 0.5f
                    val ui = floor(u).toInt()
                    val fu = u - ui

                    // Bilinear sample of the carried finger (premultiplied floats).
                    val c00 = carriedIndex(ui, vj)
                    val c10 = carriedIndex(ui + 1, vj)
                    val c01 = carriedIndex(ui, vj + 1)
                    val c11 = carriedIndex(ui + 1, vj + 1)
                    val w00 = (1f - fu) * (1f - fv)
                    val w10 = fu * (1f - fv)
                    val w01 = (1f - fu) * fv
                    val w11 = fu * fv

                    val sr = carried[c00] * w00 + carried[c10] * w10 + carried[c01] * w01 + carried[c11] * w11
                    val sg = carried[c00 + 1] * w00 + carried[c10 + 1] * w10 + carried[c01 + 1] * w01 + carried[c11 + 1] * w11
                    val sb = carried[c00 + 2] * w00 + carried[c10 + 2] * w10 + carried[c01 + 2] * w01 + carried[c11 + 2] * w11
                    val sa = carried[c00 + 3] * w00 + carried[c10 + 3] * w10 + carried[c01 + 3] * w01 + carried[c11 + 3] * w11

                    val idx = row + (px - x0)
                    val p = src[idx]
                    val a = (p ushr 24) and 0xFF
                    val af = a / 255f
                    val dr = ((p shr 16) and 0xFF) * af
                    val dg = ((p shr 8) and 0xFF) * af
                    val db = (p and 0xFF) * af

                    // Fractional selection alpha blends the modified pixel back with the original.
                    val k = blend * m * selectionWeight
                    val nr = dr + (sr - dr) * k
                    val ng = dg + (sg - dg) * k
                    val nb = db + (sb - db) * k
                    val na = a + (sa - a) * k

                    val out = pack(nr, ng, nb, na)
                    if (out != p) {
                        dst[idx] = out
                        changed = true
                    }
                }
            }
            bitmap.setPixels(dst, 0, w, x0, y0, w, h)
        }

        // Pass B: re-load the finger from the UNMODIFIED pixels under it. Lower strength
        // means the finger forgets its old paint faster and takes on the local colours.
        val pickup = (pickupPerStamp * (1f - speedFactor * 0.78f) * (0.65f + pressureFactor * 0.35f)).coerceIn(0f, 1f)
        if (pickup > 0f) {
            val originX = cx - cw * 0.5f
            val originY = cy - ch * 0.5f

            for (j in 0 until ch) {
                val wy = floor(originY + j + 0.5f).toInt()
                val ddy = wy + 0.5f - cy
                val dy2 = ddy * ddy * invRy2
                if (dy2 >= 1f) continue
                val inY = wy in y0 until y1

                for (i in 0 until cw) {
                    val wx = floor(originX + i + 0.5f).toInt()
                    val ddx = wx + 0.5f - cx
                    val d2 = ddx * ddx * invRx2 + dy2
                    if (d2 >= 1f) continue
                    val m = lut[(d2 * lutMax).toInt()] * textureCoverage(wx, wy, cx, cy)
                    if (m <= 0.002f) continue

                    val o = (j * cw + i) * 4
                    val pr: Float
                    val pg: Float
                    val pb: Float
                    val pa: Float
                    val selectionWeight = selectionAlpha(wx, wy)
                    if (inY && wx in x0 until x1 && selectionWeight > 0f) {
                        val p = src[(wy - y0) * w + (wx - x0)]
                        val a = (p ushr 24) and 0xFF
                        val af = a / 255f
                        pr = ((p shr 16) and 0xFF) * af
                        pg = ((p shr 8) and 0xFF) * af
                        pb = (p and 0xFF) * af
                        pa = a.toFloat()
                    } else {
                        pr = 0f; pg = 0f; pb = 0f; pa = 0f
                    }

                    // Transparent pixels contain no paint to pick up. Keeping the carried
                    // pigment when crossing empty canvas prevents transparent-edge fading
                    // and avoids dark/white halos from hidden RGB values.
                    val alphaWeight = (pa / 255f).coerceIn(0f, 1f)
                    val k = pickup * m * selectionWeight * alphaWeight
                    if (k > 0f) {
                        carried[o] += (pr - carried[o]) * k
                        carried[o + 1] += (pg - carried[o + 1]) * k
                        carried[o + 2] += (pb - carried[o + 2]) * k
                        carried[o + 3] += (pa - carried[o + 3]) * k
                    }
                }
            }
        }
    }


    /** Texture coverage is blended with a solid brush according to Texture Opacity. */
    private fun textureCoverage(px: Int, py: Int, cx: Float, cy: Float): Float {
        if (texture == SmudgeTexture.SOLID || textureOpacity <= 0f) return 1f
        val originX = if (textureMovement) cx else 0f
        val originY = if (textureMovement) cy else 0f
        val dx = (px + 0.5f - originX) / textureScale
        val dy = (py + 0.5f - originY) / textureScale
        val u = dx * texCos - dy * texSin
        val v = dx * texSin + dy * texCos
        val cell = when (texture) {
            SmudgeTexture.SOLID -> 1f
            SmudgeTexture.CANVAS -> if ((px + py) % max(2, textureScale.roundToInt() / 5) == 0) 0.72f else 1f
            SmudgeTexture.DIAGONAL -> periodicLine(u + v, 0.18f)
            SmudgeTexture.CROSSHATCH -> min(periodicLine(u + v, 0.18f), periodicLine(u - v, 0.18f))
            SmudgeTexture.DOTS -> {
                val fx = fract(u); val fy = fract(v)
                val d = hypot(fx - 0.5f, fy - 0.5f)
                if (textureAntialias) smoothCoverage(0.22f - d, 0.5f / textureScale) * 0.82f + 0.18f
                else if (d < 0.22f) 1f else 0.18f
            }
            SmudgeTexture.GRAIN -> {
                val hash = ((px * 374761393L + py * 668265263L) xor ((px + py) * 1442695040888963407L)).ushr(24).toInt() and 255
                0.35f + (hash / 255f) * 0.65f
            }
        }
        val pattern = if (textureInverted) 1f - cell else cell
        val aaPattern = if (textureAntialias) pattern else if (pattern >= 0.5f) 1f else 0f
        return (1f + (aaPattern - 1f) * textureOpacity).coerceIn(0f, 1f)
    }

    private fun periodicLine(value: Float, width: Float): Float {
        val f = fract(value)
        val distance = min(f, 1f - f)
        return if (textureAntialias) smoothCoverage(width - distance, 0.5f / textureScale)
        else if (distance < width) 1f else 0.15f
    }

    private fun smoothCoverage(distanceInside: Float, feather: Float): Float {
        val t = ((distanceInside + feather) / (2f * feather.coerceAtLeast(0.0001f))).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun fract(value: Float): Float = value - floor(value)

    /** Returns the full 0..1 selection coverage at a layer pixel (not a threshold). */
    private fun selectionAlpha(x: Int, y: Int): Float {
        val mask = selectionMask ?: return 1f
        if (x !in 0 until bw || y !in 0 until bh) return 0f
        return (mask[y * bw + x].toInt() and 0xFF) / 255f
    }

    /** Clamped index into [carried] (edge pixels extend). */
    private fun carriedIndex(i: Int, j: Int): Int {
        val ci = i.coerceIn(0, cw - 1)
        val cj = j.coerceIn(0, ch - 1)
        return (cj * cw + ci) * 4
    }

    /** Premultiplied floats back to a straight-alpha ARGB int. */
    private fun pack(pr: Float, pg: Float, pb: Float, pa: Float): Int {
        val a = pa.roundToInt().coerceIn(0, 255)
        if (a == 0) return 0
        val inv = 255f / pa.coerceAtLeast(0.5f)
        val r = (pr * inv).roundToInt().coerceIn(0, 255)
        val g = (pg * inv).roundToInt().coerceIn(0, 255)
        val b = (pb * inv).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private companion object {
        const val LUT_SIZE = 255

        /** Stamp spacing in brush radii (0.12 radius = 6% of the diameter). */
        const val SPACING = 0.12f
        const val MAX_STAMPS_PER_SEGMENT = 24f
    }
}
