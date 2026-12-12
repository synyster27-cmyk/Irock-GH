package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

/** Shapes available as neon stickers. Each one is a plain path in a 0..1 unit square. */
enum class NeonShape(val title: String) {
    STAR("Star"), SPARKLE("Sparkle"), HEART("Heart"), RING("Ring"),
    BOLT("Bolt"), MOON("Moon"), DIAMOND("Diamond"), ARROW("Arrow")
}

/** One sticker = a shape, an outline/filled style and a glow color. Nothing is stored; it is drawn on demand. */
data class NeonStickerSpec(val shape: NeonShape, val filled: Boolean, val color: Int)

/**
 * Draws ibis-style neon stickers entirely in code (zero storage, no third-party artwork):
 * wide blurred glow -> optional gradient fill -> tighter glow -> bright tube -> hot white core.
 * Output is a transparent square bitmap.
 */
object NeonStickerGenerator {
    /** Purple, blue, pink, orange (variants a-d). */
    val palette: List<Int> = listOf(0xFFB23CFF.toInt(), 0xFF2EA8FF.toInt(), 0xFFFF3DC9.toInt(), 0xFFFFA11E.toInt())

    private fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    private fun mixWhite(color: Int, t: Float): Int = Color.rgb(
        (Color.red(color) + (255 - Color.red(color)) * t).toInt(),
        (Color.green(color) + (255 - Color.green(color)) * t).toInt(),
        (Color.blue(color) + (255 - Color.blue(color)) * t).toInt()
    )

    /** Shape outline in the 0..1 unit square. */
    private fun unitPath(shape: NeonShape): Path = Path().apply {
        when (shape) {
            NeonShape.STAR -> {
                val cx = .5f; val cy = .54f; val outer = .5f; val inner = .215f
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val a = Math.toRadians((-90 + i * 36).toDouble())
                    val x = cx + (r * cos(a)).toFloat(); val y = cy + (r * sin(a)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            NeonShape.SPARKLE -> {
                moveTo(.5f, 0f); quadTo(.56f, .44f, 1f, .5f); quadTo(.56f, .56f, .5f, 1f)
                quadTo(.44f, .56f, 0f, .5f); quadTo(.44f, .44f, .5f, 0f); close()
            }
            NeonShape.HEART -> {
                moveTo(.5f, .92f)
                cubicTo(.08f, .62f, .02f, .30f, .22f, .16f)
                cubicTo(.36f, .06f, .48f, .14f, .5f, .28f)
                cubicTo(.52f, .14f, .64f, .06f, .78f, .16f)
                cubicTo(.98f, .30f, .92f, .62f, .5f, .92f)
                close()
            }
            NeonShape.RING -> addCircle(.5f, .5f, .44f, Path.Direction.CW)
            NeonShape.BOLT -> {
                moveTo(.64f, .03f); lineTo(.22f, .56f); lineTo(.47f, .56f)
                lineTo(.36f, .97f); lineTo(.80f, .40f); lineTo(.55f, .40f); close()
            }
            NeonShape.MOON -> {
                val outer = Path().apply { addCircle(.5f, .5f, .44f, Path.Direction.CW) }
                val bite = Path().apply { addCircle(.68f, .42f, .36f, Path.Direction.CW) }
                op(outer, bite, Path.Op.DIFFERENCE)
            }
            NeonShape.DIAMOND -> {
                moveTo(.5f, .03f); lineTo(.92f, .5f); lineTo(.5f, .97f); lineTo(.08f, .5f); close()
            }
            NeonShape.ARROW -> {
                moveTo(.04f, .37f); lineTo(.54f, .37f); lineTo(.54f, .12f); lineTo(.96f, .5f)
                lineTo(.54f, .88f); lineTo(.54f, .63f); lineTo(.04f, .63f); close()
            }
        }
    }

    /** Renders a transparent `size` x `size` sticker. */
    fun render(spec: NeonStickerSpec, size: Int): Bitmap {
        val s = size.coerceIn(16, 2048)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val pad = s * 0.17f                      // room for the glow so it never clips
        val side = s - 2f * pad
        val path = unitPath(spec.shape).apply { transform(Matrix().apply { setScale(side, side); postTranslate(pad, pad) }) }
        val color = spec.color
        val light = mixWhite(color, .55f)
        val round = CornerPathEffect(side * .035f)

        fun strokePaint(width: Float, col: Int, blur: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = width; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
            this.color = col; pathEffect = round
            if (blur > 0f) maskFilter = BlurMaskFilter(blur.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
        }

        canvas.drawPath(path, strokePaint(side * .12f, withAlpha(color, 150), side * .07f))      // wide outer glow
        if (spec.filled) {
            val box = RectF(); path.computeBounds(box, true)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL; pathEffect = round
                shader = RadialGradient(box.centerX(), box.centerY(), side * .6f,
                    intArrayOf(withAlpha(light, 185), withAlpha(color, 215)), null, Shader.TileMode.CLAMP)
                maskFilter = BlurMaskFilter((side * .012f).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(path, fill)
        }
        canvas.drawPath(path, strokePaint(side * .06f, withAlpha(color, 225), side * .03f))       // tighter glow
        canvas.drawPath(path, strokePaint(side * .03f, light, 0f))                                // neon tube
        canvas.drawPath(path, strokePaint(side * .012f, withAlpha(Color.WHITE, 240), 0f))         // hot core
        return bmp
    }

    /** Draws one sticker centred in a transparent `w` x `h` bitmap (used for thumbnails and legacy previews). */
    fun renderCentered(spec: NeonStickerSpec, w: Int, h: Int, side: Float, rotation: Float, opacity: Int): Bitmap {
        val out = Bitmap.createBitmap(w.coerceIn(1, 8192), h.coerceIn(1, 8192), Bitmap.Config.ARGB_8888)
        val sticker = render(spec, side.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = opacity.coerceIn(0, 100) * 255 / 100 }
        val c = Canvas(out)
        c.rotate(rotation, out.width / 2f, out.height / 2f)
        c.drawBitmap(sticker, (out.width - sticker.width) / 2f, (out.height - sticker.height) / 2f, paint)
        sticker.recycle()
        return out
    }
}
