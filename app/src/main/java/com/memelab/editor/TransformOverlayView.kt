package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Stage 15H: on-canvas transform frame with move, resize, rotate and pivot handles.
 * Coordinates passed to this view are in the view's pixel coordinate system.
 * The host should place it above the canvas and forward its measured size normally.
 */
class TransformOverlayView(context: Context) : View(context) {
    data class TransformState(
        val bounds: RectF,
        val rotationDegrees: Float,
        val pivot: PointF,
        val scaleX: Float,
        val scaleY: Float
    )

    private enum class Handle { NONE, MOVE, TOP_LEFT, TOP, TOP_RIGHT, RIGHT, BOTTOM_RIGHT, BOTTOM, BOTTOM_LEFT, LEFT, ROTATE, PIVOT }

    private val density = resources.displayMetrics.density
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(65, 170, 255); style = Paint.Style.STROKE; strokeWidth = 1.7f * density }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1f * density; pathEffect = android.graphics.DashPathEffect(floatArrayOf(5f*density,4f*density),0f) }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(35,135,230); style = Paint.Style.STROKE; strokeWidth = 1.5f*density }
    private val pivotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255,190,55); style = Paint.Style.STROKE; strokeWidth = 2f*density }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 12f*density; setShadowLayer(3f*density,0f,1f*density,Color.BLACK) }
    private val levelGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 90, 220, 160); style = Paint.Style.STROKE; strokeWidth = 1.2f*density
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(7f*density, 5f*density), 0f)
    }
    private val angleBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 34, 42); style = Paint.Style.FILL }
    private val angleBadgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(95, 105, 120); style = Paint.Style.STROKE; strokeWidth = 1f*density }
    private val angleBadgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13f*density; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); textAlign = Paint.Align.CENTER }

    private var base = RectF(0f,0f,1f,1f)
    private var current = RectF(base)
    private var rotation = 0f
    private var pivot = PointF()
    private var initialRotation = 0f
    private var initialPointerAngle = 0f
    private var downX = 0f
    private var downY = 0f
    private var startBounds = RectF()
    private var startPivot = PointF()
    private var active = Handle.NONE
    private var isRotationGestureActive = false
    private var minSize = 24f * density
    var keepAspectRatio: Boolean = false
    var showCenterGuides: Boolean = true
    var onTransformChanged: ((TransformState) -> Unit)? = null
    var onTransformFinished: ((TransformState) -> Unit)? = null
    /** Receives live rotation degrees and whether the rotation gesture is still active. */
    var onRotationStateChanged: ((Float, Boolean) -> Unit)? = null
    var snapRotationToCardinal: Boolean = true

    fun bindRotationState(viewModel: EditorViewModel) {
        snapRotationToCardinal = viewModel.state.snapRotationToCardinal
        onRotationStateChanged = { degrees, active ->
            if (active) viewModel.updateTransformRotation(degrees, true)
            else viewModel.endTransformRotation()
        }
    }

    fun setSnapRotationEnabled(enabled: Boolean) { snapRotationToCardinal = enabled }

    init { isClickable = true; setLayerType(View.LAYER_TYPE_SOFTWARE, null) }

    fun setTransformBounds(bounds: RectF, rotationDegrees: Float = 0f, pivotPoint: PointF? = null) {
        base = RectF(bounds); current = RectF(bounds); rotation = rotationDegrees
        pivot = pivotPoint?.let { PointF(it.x,it.y) } ?: PointF(bounds.centerX(),bounds.centerY())
        invalidate(); dispatchChange()
    }

    fun currentState(): TransformState = TransformState(RectF(current), rotation, PointF(pivot.x,pivot.y),
        current.width()/base.width().coerceAtLeast(1f), current.height()/base.height().coerceAtLeast(1f))

    fun resetTransform() { current.set(base); rotation=0f; pivot.set(base.centerX(),base.centerY()); onRotationStateChanged?.invoke(0f, false); invalidate(); dispatchChange() }

    fun setRotationDegrees(degrees: Float) {
        rotation = normalize(degrees)
        invalidate(); dispatchChange()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (current.width() <= 0f || current.height() <= 0f) return
        val corners = corners()
        val frame = Path().apply { moveTo(corners[0].x,corners[0].y); for (i in 1 until corners.size) lineTo(corners[i].x,corners[i].y); close() }
        canvas.drawPath(frame, guidePaint)
        canvas.drawPath(frame, linePaint)
        if (showCenterGuides) {
            val c = rotatePoint(current.centerX(), current.centerY())
            canvas.drawLine(c.x-9f*density,c.y,c.x+9f*density,c.y,guidePaint)
            canvas.drawLine(c.x,c.y-9f*density,c.x,c.y+9f*density,guidePaint)
        }
        val topMid = midpoint(corners[0],corners[1])
        val rotatePoint = PointF(topMid.x, topMid.y-34f*density)
        canvas.drawLine(topMid.x,topMid.y,rotatePoint.x,rotatePoint.y,linePaint)
        drawHandle(canvas,rotatePoint,true)
        corners.forEach { drawHandle(canvas,it,false) }
        for (i in 0..3) drawHandle(canvas,midpoint(corners[i],corners[(i+1)%4]),false)
        val pp = rotatePoint(pivot.x,pivot.y)
        canvas.drawCircle(pp.x,pp.y,8f*density,pivotPaint)
        canvas.drawLine(pp.x-12f*density,pp.y,pp.x+12f*density,pp.y,pivotPaint)
        canvas.drawLine(pp.x,pp.y-12f*density,pp.x,pp.y+12f*density,pivotPaint)
        val label = "${current.width().toInt()} × ${current.height().toInt()}  ·  ${rotation.toInt()}°"
        canvas.drawText(label, max(8f*density, corners[3].x), min(height-8f*density,corners[3].y+24f*density), textPaint)
        if (isRotationGestureActive) {
            val center = rotatePoint(current.centerX(), current.centerY())
            // Fixed horizontal reference makes it easier to judge whether the photo is level.
            canvas.drawLine(0f, center.y, width.toFloat(), center.y, levelGuidePaint)
            val isLevel = kotlin.math.abs(normalize(rotation)) <= 0.5f
            val badgeText = if (isLevel) "0°  ·  LEVEL" else String.format(java.util.Locale.US, "%.1f°", rotation)
            angleBadgeText.color = if (isLevel) Color.rgb(115, 235, 165) else Color.WHITE
            val badgeWidth = max(76f*density, angleBadgeText.measureText(badgeText) + 24f*density)
            val badgeHeight = 30f*density
            val badgeX = (center.x - badgeWidth / 2f).coerceIn(8f*density, (width - badgeWidth - 8f*density).coerceAtLeast(8f*density))
            val badgeY = (rotatePoint.y - 48f*density).coerceIn(8f*density, (height - badgeHeight - 8f*density).coerceAtLeast(8f*density))
            val badge = RectF(badgeX, badgeY, badgeX + badgeWidth, badgeY + badgeHeight)
            angleBadgePaint.color = if (isLevel) Color.rgb(27, 62, 46) else Color.rgb(30, 34, 42)
            angleBadgeStroke.color = if (isLevel) Color.rgb(90, 210, 145) else Color.rgb(95, 105, 120)
            canvas.drawRoundRect(badge, 15f*density, 15f*density, angleBadgePaint)
            canvas.drawRoundRect(badge, 15f*density, 15f*density, angleBadgeStroke)
            val baseline = badge.centerY() - (angleBadgeText.ascent() + angleBadgeText.descent()) / 2f
            canvas.drawText(badgeText, badge.centerX(), baseline, angleBadgeText)
        }
    }

    private fun drawHandle(canvas: Canvas, p: PointF, round: Boolean) {
        val r = if (round) 6f*density else 5.5f*density
        if (round) canvas.drawCircle(p.x,p.y,r,handlePaint) else canvas.drawRect(p.x-r,p.y-r,p.x+r,p.y+r,handlePaint)
        if (round) canvas.drawCircle(p.x,p.y,r,handleStroke) else canvas.drawRect(p.x-r,p.y-r,p.x+r,p.y+r,handleStroke)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX=event.x; downY=event.y; startBounds=RectF(current); startPivot=PointF(pivot.x,pivot.y)
                active=hitTest(event.x,event.y)
                if (active == Handle.NONE) return false
                initialRotation=rotation
                if (active == Handle.ROTATE) { isRotationGestureActive = true; onRotationStateChanged?.invoke(rotation, true); invalidate() }
                val center=rotatePoint(current.centerX(),current.centerY())
                initialPointerAngle=angle(center.x,center.y,event.x,event.y)
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (active == Handle.NONE) return false
                val dx=event.x-downX; val dy=event.y-downY
                when(active) {
                    Handle.MOVE -> { current.set(startBounds); current.offset(dx,dy); pivot.set(startPivot.x+dx,startPivot.y+dy) }
                    Handle.PIVOT -> { val local=unrotate(event.x,event.y); pivot.set(local.x,local.y) }
                    Handle.ROTATE -> {
                        val c=rotatePoint(startBounds.centerX(),startBounds.centerY())
                        rotation=normalize(initialRotation + angle(c.x,c.y,event.x,event.y)-initialPointerAngle)
                        if (snapRotationToCardinal) rotation = snapCardinal(rotation)
                        onRotationStateChanged?.invoke(rotation, true)
                    }
                    else -> resizeFromHandle(active,event.x,event.y)
                }
                invalidate(); dispatchChange(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (active != Handle.NONE) {
                    if (active == Handle.ROTATE) { onRotationStateChanged?.invoke(rotation, false); isRotationGestureActive = false; invalidate() }
                    active=Handle.NONE; onTransformFinished?.invoke(currentState()); performClick(); return true
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    private fun resizeFromHandle(handle: Handle, x: Float, y: Float) {
        val p=unrotate(x,y)
        val left=handle in listOf(Handle.TOP_LEFT,Handle.LEFT,Handle.BOTTOM_LEFT)
        val right=handle in listOf(Handle.TOP_RIGHT,Handle.RIGHT,Handle.BOTTOM_RIGHT)
        val top=handle in listOf(Handle.TOP_LEFT,Handle.TOP,Handle.TOP_RIGHT)
        val bottom=handle in listOf(Handle.BOTTOM_LEFT,Handle.BOTTOM,Handle.BOTTOM_RIGHT)
        var l=startBounds.left; var t=startBounds.top; var r=startBounds.right; var b=startBounds.bottom
        if(left) l=min(p.x,r-minSize) else if(right) r=max(p.x,l+minSize)
        if(top) t=min(p.y,b-minSize) else if(bottom) b=max(p.y,t+minSize)
        if(keepAspectRatio && (left||right) && (top||bottom)) {
            val ratio=startBounds.width()/startBounds.height().coerceAtLeast(1f)
            val w=r-l; val h=b-t
            if(w/startBounds.width() > h/startBounds.height()) { val nh=w/ratio; if(top) t=b-nh else b=t+nh }
            else { val nw=h*ratio; if(left) l=r-nw else r=l+nw }
        }
        current.set(l,t,r,b)
    }

    private fun hitTest(x:Float,y:Float): Handle {
        val c=corners(); val topMid=midpoint(c[0],c[1]); val rot=PointF(topMid.x,topMid.y-34f*density)
        val pp=rotatePoint(pivot.x,pivot.y); val radius=18f*density
        if(distance(x,y,pp.x,pp.y)<radius) return Handle.PIVOT
        if(distance(x,y,rot.x,rot.y)<radius) return Handle.ROTATE
        val names=listOf(Handle.TOP_LEFT,Handle.TOP_RIGHT,Handle.BOTTOM_RIGHT,Handle.BOTTOM_LEFT)
        for(i in c.indices) if(distance(x,y,c[i].x,c[i].y)<radius) return names[i]
        val mids=listOf(midpoint(c[0],c[1]),midpoint(c[1],c[2]),midpoint(c[2],c[3]),midpoint(c[3],c[0]))
        val midNames=listOf(Handle.TOP,Handle.RIGHT,Handle.BOTTOM,Handle.LEFT)
        for(i in mids.indices) if(distance(x,y,mids[i].x,mids[i].y)<radius) return midNames[i]
        return if(pointInsideRotated(x,y)) Handle.MOVE else Handle.NONE
    }

    private fun pointInsideRotated(x:Float,y:Float):Boolean { val p=unrotate(x,y); return current.contains(p.x,p.y) }
    private fun corners():List<PointF> = listOf(rotatePoint(current.left,current.top),rotatePoint(current.right,current.top),rotatePoint(current.right,current.bottom),rotatePoint(current.left,current.bottom))
    private fun rotatePoint(x:Float,y:Float):PointF { val cx=current.centerX(); val cy=current.centerY(); val a=Math.toRadians(rotation.toDouble()); val dx=x-cx; val dy=y-cy; return PointF((cx+dx*cos(a)-dy*sin(a)).toFloat(),(cy+dx*sin(a)+dy*cos(a)).toFloat()) }
    private fun unrotate(x:Float,y:Float):PointF { val cx=current.centerX(); val cy=current.centerY(); val a=-Math.toRadians(rotation.toDouble()); val dx=x-cx; val dy=y-cy; return PointF((cx+dx*cos(a)-dy*sin(a)).toFloat(),(cy+dx*sin(a)+dy*cos(a)).toFloat()) }
    private fun midpoint(a:PointF,b:PointF)=PointF((a.x+b.x)/2f,(a.y+b.y)/2f)
    private fun angle(cx:Float,cy:Float,x:Float,y:Float)=Math.toDegrees(atan2((y-cy).toDouble(),(x-cx).toDouble())).toFloat()
    private fun distance(x:Float,y:Float,cx:Float,cy:Float)=hypot(x-cx,y-cy)
    private fun normalize(v:Float):Float { var n=v%360f; if(n>180f)n-=360f; if(n < -180f)n+=360f; return n }
    private fun snapCardinal(value: Float): Float {
        val angle = normalize(value)
        val cardinals = floatArrayOf(0f, 90f, -90f, 180f, -180f)
        val nearest = cardinals.minByOrNull { kotlin.math.abs(normalize(angle - it)) } ?: return angle
        return if (kotlin.math.abs(normalize(angle - nearest)) <= 2f) normalize(nearest) else angle
    }
    private fun dispatchChange() { onTransformChanged?.invoke(currentState()) }
}
