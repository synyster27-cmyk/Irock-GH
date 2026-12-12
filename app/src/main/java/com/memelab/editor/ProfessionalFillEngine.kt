package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Stage 34 raster fill primitives. Coverage is 0..255 and is always applied antialiased. */
object ProfessionalFillEngine {
    enum class GradientType { LINEAR, RADIAL, CONICAL }

    data class GradientSpec(
        val colors: List<Int> = listOf(Color.BLACK, Color.WHITE),
        val positions: List<Float> = emptyList(),
        val type: GradientType = GradientType.LINEAR,
        val angleDegrees: Float = 0f,
        val centerX: Float = .5f,
        val centerY: Float = .5f,
        val radius: Float = .5f,
        val opacity: Int = 100,
        val reverse: Boolean = false,
        val scale: Float = 1f
    ) {
        fun normalized(): GradientSpec {
            val safeColors = colors.take(16).ifEmpty { listOf(Color.BLACK, Color.WHITE) }
            val safePositions = if (positions.size == safeColors.size && positions.zipWithNext().all { it.first <= it.second })
                positions.map { it.coerceIn(0f, 1f) } else safeColors.indices.map { it.toFloat() / (safeColors.size - 1).coerceAtLeast(1) }
            return copy(colors = safeColors, positions = safePositions, centerX = centerX.coerceIn(0f,1f),
                centerY = centerY.coerceIn(0f,1f), radius = radius.coerceIn(.01f,1.5f), opacity = opacity.coerceIn(0,100), scale = scale.coerceIn(.05f,20f))
        }
    }

    data class Region(val coverage: ByteArray, val pixelCount: Int)

    /** Renders a gradient over the source while preserving source alpha and selection feathering. */
    fun renderGradient(source: Bitmap, spec: GradientSpec, coverage: ByteArray? = null): Bitmap {
        require(coverage == null || coverage.size == source.width * source.height) { "Coverage dimensions do not match source" }
        val s = spec.normalized(); val w = source.width; val h = source.height
        val pixels = IntArray(w*h); source.getPixels(pixels,0,w,0,0,w,h)
        val maxDim = max(w,h).toFloat().coerceAtLeast(1f)
        val sx = s.centerX * (w-1); val sy = s.centerY * (h-1)
        val angle = Math.toRadians(s.angleDegrees.toDouble())
        val dx = kotlin.math.cos(angle).toFloat(); val dy = kotlin.math.sin(angle).toFloat()
        val denom = (sqrt(((w*dx)*(w*dx)+(h*dy)*(h*dy)).toDouble()).toFloat() * s.scale).coerceAtLeast(1f)
        for (y in 0 until h) for (x in 0 until w) {
            val i=y*w+x; val old=pixels[i]; val alpha=Color.alpha(old)
            if(alpha==0) continue
            val raw = when(s.type) {
                GradientType.LINEAR -> ((((x-sx)*dx+(y-sy)*dy) / denom) + .5f).coerceIn(0f,1f)
                GradientType.RADIAL -> (sqrt((x-sx)*(x-sx)+(y-sy)*(y-sy))/(maxDim*s.radius*s.scale)).coerceIn(0f,1f)
                GradientType.CONICAL -> {
                    val a=Math.toDegrees(atan2((y-sy).toDouble(),(x-sx).toDouble())).toFloat()
                    ((a-s.angleDegrees+720f)%360f)/360f
                }
            }
            val t=if(s.reverse) 1f-raw else raw
            val color=sample(s.colors,s.positions,t)
            val mask=(coverage?.get(i)?.toInt()?.and(255) ?: 255) / 255f
            val blend=(s.opacity/100f)*mask
            pixels[i]=Color.argb(alpha, mix(Color.red(old),Color.red(color),blend),
                mix(Color.green(old),Color.green(color),blend), mix(Color.blue(old),Color.blue(color),blend))
        }
        return Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { it.setPixels(pixels,0,w,0,0,w,h) }
    }

    /** Creates a bucket region. Non-contiguous mode selects every pixel matching the seed. */
    fun floodRegion(pixels: IntArray, width: Int, height: Int, seedX: Int, seedY: Int,
                    tolerance: Int, contiguous: Boolean = true, gapCloseRadius: Int = 0,
                    compareAlpha: Boolean = false): Region {
        require(width > 0 && height > 0 && pixels.size == width*height)
        val sx=seedX.coerceIn(0,width-1); val sy=seedY.coerceIn(0,height-1)
        val seed=pixels[sy*width+sx]; val tol=tolerance.coerceIn(0,255)
        fun matches(c:Int):Boolean {
            val dr=Color.red(c)-Color.red(seed); val dg=Color.green(c)-Color.green(seed); val db=Color.blue(c)-Color.blue(seed)
            val da=if(compareAlpha) Color.alpha(c)-Color.alpha(seed) else 0
            return max(max(kotlin.math.abs(dr),kotlin.math.abs(dg)),max(kotlin.math.abs(db),kotlin.math.abs(da)))<=tol
        }
        val mask=ByteArray(pixels.size)
        if(!contiguous) {
            for(i in pixels.indices) if(matches(pixels[i])) mask[i]=(-1).toByte()
        } else {
            val queue=IntArray(pixels.size); var head=0; var tail=0; val start=sy*width+sx
            if(matches(seed)) { queue[tail++]=start; mask[start]=(-1).toByte() }
            while(head<tail) {
                val i=queue[head++]; val x=i%width; val y=i/width
                if(x>0) tail=enqueue(i-1, pixels, mask, queue, tail, ::matches)
                if(x+1<width) tail=enqueue(i+1, pixels, mask, queue, tail, ::matches)
                if(y>0) tail=enqueue(i-width, pixels, mask, queue, tail, ::matches)
                if(y+1<height) tail=enqueue(i+width, pixels, mask, queue, tail, ::matches)
            }
        }
        val radius=gapCloseRadius.coerceIn(0,8)
        val closed=if(radius>0) closeSmallGaps(mask,width,height,radius) else mask
        return Region(closed,closed.count { it.toInt()!=0 })
    }

    private fun enqueue(i:Int,pixels:IntArray,mask:ByteArray,q:IntArray,tail:Int,match:(Int)->Boolean):Int {
        if(mask[i].toInt()==0 && match(pixels[i])) { mask[i]=(-1).toByte(); q[tail]=i; return tail+1 }
        return tail
    }

    /** Morphological closing smooths tiny pinholes in the resulting region; it does not alter source pixels. */
    private fun closeSmallGaps(input:ByteArray,w:Int,h:Int,r:Int):ByteArray {
        val dilated=ByteArray(input.size)
        for(y in 0 until h) for(x in 0 until w) {
            var on=false
            loop@ for(yy in max(0,y-r)..min(h-1,y+r)) for(xx in max(0,x-r)..min(w-1,x+r))
                if(input[yy*w+xx].toInt()!=0) { on=true; break@loop }
            if(on) dilated[y*w+x]=(-1).toByte()
        }
        val out=ByteArray(input.size)
        for(y in 0 until h) for(x in 0 until w) {
            var on=true
            loop@ for(yy in max(0,y-r)..min(h-1,y+r)) for(xx in max(0,x-r)..min(w-1,x+r))
                if(dilated[yy*w+xx].toInt()==0) { on=false; break@loop }
            if(on) out[y*w+x]=(-1).toByte()
        }
        return out
    }

    private fun sample(colors:List<Int>,positions:List<Float>,t:Float):Int {
        if(colors.size==1) return colors[0]
        var i=0; while(i<colors.size-2 && t>positions[i+1]) i++
        val span=(positions[i+1]-positions[i]).coerceAtLeast(.0001f)
        val f=((t-positions[i])/span).coerceIn(0f,1f); val a=colors[i]; val b=colors[i+1]
        return Color.argb(mix(Color.alpha(a),Color.alpha(b),f),mix(Color.red(a),Color.red(b),f),
            mix(Color.green(a),Color.green(b),f),mix(Color.blue(a),Color.blue(b),f))
    }
    private fun mix(a:Int,b:Int,t:Float)= (a+(b-a)*t).toInt().coerceIn(0,255)
}
