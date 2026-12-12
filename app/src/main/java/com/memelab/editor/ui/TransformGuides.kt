package com.memelab.editor.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Smart alignment helper for the layer-transform gestures (PicsArt / Instagram-Stories style):
 *
 *  - **Rotation snap**: within +-[ROTATION_SNAP_DEG] of every multiple of 45 degrees (0, +-45, +-90, +-135, 180)
 *    the angle locks to it, the angle pill turns yellow and the phone gives a haptic tick.
 *  - **Angle pill**: floating "+15deg" / "-15deg" / "0deg" badge above the layer while it is being rotated; it
 *    lingers [PILL_HIDE_DELAY_MS] after the fingers lift, then fades out.
 *  - **Position snap** (threshold [POSITION_SNAP_DP] dp on screen, whatever the zoom):
 *      * layer centre -> canvas centre   (solid cyan line)
 *      * layer edges  -> safe margins and other layers' edges, centre -> other layers' centres (dashed yellow)
 *
 * It is deliberately decoupled from gesture state: the host reports plain numbers (angles, a centre and a
 * bounding box) and gets back the adjusted values. It never reads or mutates a layer, so adding stickers or
 * other layer types later only means passing their bounding boxes in.
 *
 * Coordinates are canvas pixels (the same space the layers live in); [draw] must be called with the canvas
 * already under the view matrix. Guides are screen-only, they are never part of an export render.
 */
class TransformGuides(
    density: Float,
    private val requestRedraw: () -> Unit,
    private val performHaptic: () -> Unit
) {
    /** Master switch (the Layers-panel toggle). When off, every call is a pass-through and nothing is drawn. */
    var enabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) reset()
            requestRedraw()
        }

    private val dp = density

    // ── per-gesture snapshot ─────────────────────────────────────────────────────────────────
    private var canvasW = 0f
    private var canvasH = 0f
    private var viewScale = 1f
    private val others = ArrayList<RectF>()
    private var gestureActive = false

    // ── what is currently shown ──────────────────────────────────────────────────────────────
    private class Guide(val pos: Float, val solid: Boolean)
    private val verticalGuides = ArrayList<Guide>()      // x = pos, full canvas height
    private val horizontalGuides = ArrayList<Guide>()    // y = pos, full canvas width
    private var lastGuideX = Float.NaN                   // for "tick only when a guide newly engages"
    private var lastGuideY = Float.NaN
    private var snappedAngleTarget = Float.NaN

    private var pillAngle = 0
    private var pillLevel = false                        // snapped to a multiple of 45 -> highlighted pill
    private var pillShown = false
    private var pillAlpha = 0f
    private val pillAnchor = RectF()
    private var hasAnchor = false

    private val handler = Handler(Looper.getMainLooper())
    private val startFade = Runnable { fadePill() }
    private var fadeAnimator: ValueAnimator? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val pillRect = RectF()

    // ── gesture lifecycle ────────────────────────────────────────────────────────────────────

    /**
     * Call once when a transform gesture starts. [otherBoxes] are the (axis-aligned, rotated-bounds) boxes of the
     * *other* visible layers, in canvas pixels. They are snapshotted because they do not move during the gesture.
     */
    fun begin(canvasWidth: Int, canvasHeight: Int, zoom: Float, otherBoxes: List<RectF>) {
        if (!enabled) return
        cancelFade()
        pillShown = false; pillAlpha = 0f; hasAnchor = false
        canvasW = canvasWidth.toFloat(); canvasH = canvasHeight.toFloat()
        viewScale = zoom.coerceAtLeast(0.0001f)
        others.clear(); others.addAll(otherBoxes)
        lastGuideX = Float.NaN; lastGuideY = Float.NaN; snappedAngleTarget = Float.NaN
        gestureActive = true
    }

    val isGestureActive: Boolean get() = gestureActive

    /** Fingers lifted: guide lines vanish now, the pill stays [PILL_HIDE_DELAY_MS] and then fades. */
    fun end() {
        gestureActive = false
        verticalGuides.clear(); horizontalGuides.clear()
        if (pillShown) handler.postDelayed(startFade, PILL_HIDE_DELAY_MS) else hasAnchor = false
        requestRedraw()
    }

    /** Drops everything immediately (toggle switched off, view detached). */
    fun reset() {
        cancelFade()
        gestureActive = false
        verticalGuides.clear(); horizontalGuides.clear()
        pillShown = false; pillAlpha = 0f; hasAnchor = false
    }

    // ── rotation ─────────────────────────────────────────────────────────────────────────────

    /**
     * Snaps a raw gesture angle (degrees, clockwise positive) and updates the pill.
     *
     * [startDeg] is the layer's angle when the gesture began. Snapping and the pill only engage once the layer has
     * actually been turned more than [ROTATION_INTENT_DEG]; below that the start angle is kept, so a pure pinch-zoom or a
     * light touch never leaves a stray +1 / -1 degree on the layer.
     * Returns the angle to store, normalised to (-180, 180].
     */
    fun snapRotation(rawDeg: Float, startDeg: Float): Float {
        if (!enabled) return rawDeg
        val raw = normalize180(rawDeg)
        val turned = abs(normalize180(raw - normalize180(startDeg)))
        // Dead zone: a twist smaller than the intent threshold is treated as accidental and ignored, so the layer
        // keeps its starting angle (no stray +1 / -1 degree left over from a jittery pinch or a light touch).
        if (turned < ROTATION_INTENT_DEG && !pillShown) return startDeg

        val target = nearestSnapAngle(raw)
        val snapped = abs(raw - target) <= ROTATION_SNAP_DEG
        val out = if (snapped) normalize180(target) else raw

        if (snapped && snappedAngleTarget != target) performHaptic()       // tick when a snap point engages
        snappedAngleTarget = if (snapped) target else Float.NaN

        pillAngle = out.roundToInt()
        pillLevel = snapped
        cancelFade()
        pillShown = true
        pillAlpha = 1f
        requestRedraw()
        return out
    }

    /**
     * Two-finger twist filter. Fingers never stay perfectly parallel, so every pinch-zoom twists the layer a few
     * degrees by accident. The first [PINCH_TWIST_LOCK_DEG] of twist is therefore ignored; beyond that the layer follows
     * the fingers, easing in from the lock edge so there is no jump. [deltaDeg] is the current two-finger angle minus the
     * angle when the pinch started; the result is the twist to add to the layer's starting angle. Pass-through when
     * smart guides are off.
     */
    fun pinchTwist(deltaDeg: Float): Float {
        if (!enabled) return deltaDeg
        val d = normalize180(deltaDeg)
        val beyond = abs(d) - PINCH_TWIST_LOCK_DEG
        return if (beyond <= 0f) 0f else if (d > 0f) beyond else -beyond
    }

    // ── position ─────────────────────────────────────────────────────────────────────────────

    /**
     * Snaps a layer whose axis-aligned bounding box is centred on ([cx], [cy]) with half extents [halfW] x [halfH]
     * and returns the adjusted centre. Also records the box for the angle pill and decides which guide lines to draw.
     */
    fun snapPosition(cx: Float, cy: Float, halfW: Float, halfH: Float): PointF {
        if (!enabled || !gestureActive) return PointF(cx, cy)
        val threshold = POSITION_SNAP_DP * dp / viewScale            // 10 dp on screen -> canvas pixels
        val margin = SAFE_MARGIN_FRACTION * min(canvasW, canvasH)

        // Targets per axis. `center` targets only match the layer's centre, edge targets only its edges.
        val xTargets = ArrayList<Target>(3 + others.size * 3)
        xTargets += Target(canvasW / 2f, isCenter = true, solid = true)
        xTargets += Target(margin, isCenter = false, solid = false)
        xTargets += Target(canvasW - margin, isCenter = false, solid = false)
        val yTargets = ArrayList<Target>(3 + others.size * 3)
        yTargets += Target(canvasH / 2f, isCenter = true, solid = true)
        yTargets += Target(margin, isCenter = false, solid = false)
        yTargets += Target(canvasH - margin, isCenter = false, solid = false)
        for (o in others) {
            xTargets += Target(o.left, false, false); xTargets += Target(o.right, false, false); xTargets += Target(o.centerX(), true, false)
            yTargets += Target(o.top, false, false); yTargets += Target(o.bottom, false, false); yTargets += Target(o.centerY(), true, false)
        }

        val dx = solveAxis(floatArrayOf(cx - halfW, cx, cx + halfW), xTargets, threshold, verticalGuides)
        val dy = solveAxis(floatArrayOf(cy - halfH, cy, cy + halfH), yTargets, threshold, horizontalGuides)

        // Haptic tick only when a guide newly engages, not on every move event while it stays locked.
        val gx = verticalGuides.firstOrNull()?.pos ?: Float.NaN
        val gy = horizontalGuides.firstOrNull()?.pos ?: Float.NaN
        if ((!gx.isNaN() && gx != lastGuideX) || (!gy.isNaN() && gy != lastGuideY)) performHaptic()
        lastGuideX = gx; lastGuideY = gy

        val nx = cx + dx; val ny = cy + dy
        pillAnchor.set(nx - halfW, ny - halfH, nx + halfW, ny + halfH); hasAnchor = true
        requestRedraw()
        return PointF(nx, ny)
    }

    /** For rotate-only gestures (the layer must not move): just tells the pill where the layer is. */
    fun trackBounds(box: RectF) {
        if (!enabled) return
        pillAnchor.set(box); hasAnchor = true
        if (pillShown) requestRedraw()
    }

    private class Target(val pos: Float, val isCenter: Boolean, val solid: Boolean)

    /**
     * One axis of snapping. [features] = [min edge, centre, max edge] of the moving box on this axis.
     * Picks the smallest |delta| within [threshold] (canvas centre wins ties), then collects every target
     * that the shifted box lines up with so all aligned guides are drawn together.
     */
    private fun solveAxis(features: FloatArray, targets: List<Target>, threshold: Float, out: MutableList<Guide>): Float {
        var best = Float.NaN
        var bestScore = Float.MAX_VALUE
        for (f in 0..2) {
            val featureIsCenter = f == 1
            for (t in targets) {
                if (t.isCenter != featureIsCenter) continue
                val delta = t.pos - features[f]
                if (abs(delta) > threshold) continue
                val score = abs(delta) - if (t.solid) 0.01f else 0f          // tiny bias: canvas centre first
                if (score < bestScore) { bestScore = score; best = delta }
            }
        }
        out.clear()
        if (best.isNaN()) return 0f
        val tolerance = 1f / viewScale                                         // "aligned" = within one screen pixel
        for (f in 0..2) {
            for (t in targets) {
                if (t.isCenter != (f == 1)) continue
                if (abs(t.pos - (features[f] + best)) <= tolerance && out.none { it.pos == t.pos }) out += Guide(t.pos, t.solid)
            }
        }
        return best
    }

    // ── drawing ──────────────────────────────────────────────────────────────────────────────

    /** Draws guide lines and the angle pill. Call with the canvas already under the view matrix. */
    fun draw(canvas: Canvas, zoom: Float) {
        if (!enabled) return
        viewScale = zoom.coerceAtLeast(0.0001f)
        val px = dp / viewScale                                              // 1 dp expressed in canvas pixels

        if (verticalGuides.isNotEmpty() || horizontalGuides.isNotEmpty()) {
            linePaint.strokeWidth = 1.25f * px
            for (g in verticalGuides) { styleLine(g, px); canvas.drawLine(g.pos, 0f, g.pos, canvasH, linePaint) }
            for (g in horizontalGuides) { styleLine(g, px); canvas.drawLine(0f, g.pos, canvasW, g.pos, linePaint) }
            linePaint.pathEffect = null
        }
        if (pillShown && pillAlpha > 0.01f && hasAnchor) drawPill(canvas, px)
    }

    private fun styleLine(g: Guide, px: Float) {
        linePaint.color = if (g.solid) COLOR_CENTER else COLOR_EDGE
        linePaint.pathEffect = if (g.solid) null else DashPathEffect(floatArrayOf(7f * px, 5f * px), 0f)
    }

    private fun drawPill(canvas: Canvas, px: Float) {
        val label = formatAngle(pillAngle)
        textPaint.textSize = 13f * px
        val w = textPaint.measureText(label) + 20f * px
        val h = 26f * px
        val m = 8f * px
        // Above the layer's bounding box; if there is no room, top-centre of the canvas instead.
        var left = pillAnchor.centerX() - w / 2f
        var top = pillAnchor.top - 10f * px - h
        if (top < m) { left = canvasW / 2f - w / 2f; top = m }
        left = left.coerceIn(m, (canvasW - w - m).coerceAtLeast(m))
        pillRect.set(left, top, left + w, top + h)

        pillPaint.color = withAlpha(if (pillLevel) COLOR_LEVEL_BG else COLOR_PILL_BG, pillAlpha)
        canvas.drawRoundRect(pillRect, h / 2f, h / 2f, pillPaint)
        textPaint.color = withAlpha(if (pillLevel) COLOR_LEVEL_TEXT else Color.WHITE, pillAlpha)
        canvas.drawText(label, pillRect.centerX(), pillRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
    }

    private fun fadePill() {
        fadeAnimator = ValueAnimator.ofFloat(pillAlpha, 0f).apply {
            duration = FADE_MS
            addUpdateListener { pillAlpha = it.animatedValue as Float; requestRedraw() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { pillShown = false; hasAnchor = false; requestRedraw() }
            })
            start()
        }
    }

    private fun cancelFade() {
        handler.removeCallbacks(startFade)
        fadeAnimator?.removeAllListeners()
        fadeAnimator?.cancel()
        fadeAnimator = null
    }

    private fun withAlpha(color: Int, a: Float) =
        Color.argb((Color.alpha(color) * a.coerceIn(0f, 1f)).roundToInt(), Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        const val ROTATION_SNAP_DEG = 2f            // snap radius around every multiple of 45 degrees
        const val PINCH_TWIST_LOCK_DEG = 6f         // accidental-twist dead zone for two-finger pinches
        const val ROTATION_INTENT_DEG = 1f          // layer must be turned this far before snapping / the pill engage
        const val POSITION_SNAP_DP = 10f
        const val SAFE_MARGIN_FRACTION = 0.04f      // safe margin = 4% of the canvas's short side
        const val PILL_HIDE_DELAY_MS = 500L
        private const val FADE_MS = 180L

        private val COLOR_CENTER = 0xFF22D3EE.toInt()       // cyan, canvas-centre guide
        private val COLOR_EDGE = 0xFFFACC15.toInt()         // yellow, margin / other-layer guides
        private val COLOR_PILL_BG = 0xCC111114.toInt()
        private val COLOR_LEVEL_BG = 0xFFFACC15.toInt()
        private val COLOR_LEVEL_TEXT = 0xFF111114.toInt()

        /** Wraps any angle into (-180, 180]. */
        fun normalize180(deg: Float): Float {
            var r = deg % 360f
            if (r > 180f) r -= 360f
            if (r <= -180f) r += 360f
            return r
        }

        /** Nearest multiple of 45 degrees (0, +-45, +-90, +-135, 180) to an angle already in (-180, 180]. */
        fun nearestSnapAngle(deg: Float): Float = (deg / 45f).roundToInt() * 45f

        /** "0deg", "+15deg", "-15deg" (whole degrees); 180 has no sign. */
        fun formatAngle(deg: Int): String = when {
            deg == 0 -> "0°"
            abs(deg) == 180 -> "180°"
            deg > 0 -> "+$deg°"
            else -> "$deg°"
        }

        /**
         * Axis-aligned bounds of a [w] x [h] rectangle centred at ([cx], [cy]) and rotated by [deg].
         * Half extents of a rotated rectangle:  hw' = |w/2 cos t| + |h/2 sin t|,  hh' = |w/2 sin t| + |h/2 cos t|.
         */
        fun rotatedBounds(cx: Float, cy: Float, w: Float, h: Float, deg: Float): RectF {
            val t = Math.toRadians(deg.toDouble())
            val c = abs(cos(t)).toFloat(); val s = abs(sin(t)).toFloat()
            val hw = w / 2f * c + h / 2f * s
            val hh = w / 2f * s + h / 2f * c
            return RectF(cx - hw, cy - hh, cx + hw, cy + hh)
        }
    }
}
