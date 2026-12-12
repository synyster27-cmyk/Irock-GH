package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.*
import kotlin.random.Random

/** Built-in procedural materials. Every preset is generated locally; no image assets are required. */
enum class MaterialPreset(val title: String, val group: String, val defaultAngle: Float = 0f, val defaultTile: Int = 64, val thumbTile: Int = 48) {
    DOT_FINE("Dot Tone · Fine", "Screentones", 45f),
    DOT_MEDIUM("Dot Tone · Medium", "Screentones", 45f),
    DOT_COARSE("Dot Tone · Coarse", "Screentones", 45f),
    LINE_HORIZONTAL("Line Tone · Horizontal", "Screentones"),
    LINE_VERTICAL("Line Tone · Vertical", "Screentones", 90f),
    LINE_DIAGONAL("Line Tone · Diagonal", "Screentones", 45f),
    CROSS_HATCH("Cross-Hatch Tone", "Screentones", 45f),
    SPEED_LINES("Manga Speed Lines", "Screentones"),
    CHECKERBOARD("Checkerboard", "Patterns"),
    GINGHAM("Gingham Plaid", "Patterns"),
    POLKA_DOTS("Polka Dots", "Patterns"),
    HEXAGON("Hexagon Grid", "Patterns"),
    PAPER_NOISE("Subtle Paper Noise", "Patterns"),
    TRIANGLES("Triangles", "Geometric"),
    ARGYLE("Argyle", "Geometric"),
    WAVES("Waves", "Geometric"),
    ZIGZAG("Zigzag", "Geometric"),
    SCALES("Fish Scales", "Geometric"),
    PINSTRIPE("Pinstripe", "Stripes"),
    AWNING("Awning Stripes", "Stripes"),
    STARFIELD("Starfield", "Space"),
    SPARKLES("Sparkles", "Space"),
    SPACE_GRID("Space Grid", "Space"),
    FROSTED_GLASS("Frosted Glass", "Glass"),
    GLASS_BLOCKS("Glass Blocks", "Glass"),
    RAIN_DROPS("Rain Drops", "Glass"),
    REEDED_GLASS("Reeded Glass", "Glass"),
    LEADED_GLASS("Leaded Diamond Glass", "Glass"),
    STAINED_GLASS("Stained Glass", "Glass"),
    GLASS_HAMMERED("Hammered Glass", "Glass", 0f, 256, 170),
    GLASS_FROST("Fine Frost Glass", "Glass", 0f, 192, 160),
    PAPER_TORN_WHITE("White Frame", "Paper Frames"),
    PAPER_TORN_KRAFT("Kraft Frame", "Paper Frames"),
    PAPER_TORN_BLACK("Black Frame", "Paper Frames"),
    EDGE_TOP_WHITE("Top · White", "Torn Edges"),
    EDGE_RIGHT_WHITE("Right · White", "Torn Edges"),
    EDGE_BOTTOM_WHITE("Bottom · White", "Torn Edges"),
    EDGE_LEFT_WHITE("Left · White", "Torn Edges"),
    EDGE_TOP_KRAFT("Top · Kraft", "Torn Edges"),
    EDGE_RIGHT_KRAFT("Right · Kraft", "Torn Edges"),
    EDGE_BOTTOM_KRAFT("Bottom · Kraft", "Torn Edges"),
    EDGE_LEFT_KRAFT("Left · Kraft", "Torn Edges"),
    TAPE_MASKING("Masking Tape", "Taped Corners"),
    TAPE_WASHI("Washi Tape · Pink", "Taped Corners"),
    TAPE_CLEAR("Clear Tape", "Taped Corners"),
    CLOUDS_SOFT("Soft Clouds", "Clouds", 0f, 256, 170),
    CLOUDS_MIST("Mist", "Clouds", 0f, 256, 170),
    CLOUDS_SKY("Blue Sky", "Clouds", 0f, 256, 170),
    CLOUDS_STORM("Storm Clouds", "Clouds", 0f, 256, 170),
    CLOUDS_SUNSET("Sunset Clouds", "Clouds", 0f, 256, 170),
    CLOUDS_CARTOON("Cartoon Clouds", "Clouds", 0f, 256, 170),
    NIGHT_SKY("Starry Night", "Night", 0f, 256, 170),
    NIGHT_STARS_CLEAR("Stars Overlay", "Night", 0f, 256, 170),
    FOG_BOTTOM("Bottom Fog", "Fog Gradients", 0f, 64, 16),
    FOG_TOP("Top Fog", "Fog Gradients", 0f, 64, 16),
    FOG_EDGES("Edge Fog", "Fog Gradients", 0f, 64, 64),
    SMOKE_WHITE("White Smoke", "Smoke", 0f, 256, 170),
    SMOKE_DARK("Dark Smoke", "Smoke", 0f, 256, 170),
    SMOKE_VIOLET("Violet Smoke", "Smoke", 0f, 256, 170),
    GLITTER_GOLD("Gold Glitter", "Glitter", 0f, 128, 128),
    GLITTER_SILVER("Silver Glitter", "Glitter", 0f, 128, 128),
    GLITTER_HOLO("Holo Glitter", "Glitter", 0f, 128, 128),
    SPARKS("Embers", "Sparks & Bokeh", 0f, 256, 170),
    BOKEH_WARM("Warm Bokeh", "Sparks & Bokeh", 0f, 256, 170),
    BOKEH_COOL("Cool Bokeh", "Sparks & Bokeh", 0f, 256, 170),
    LEAK_WARM("Warm Leak", "Light Leaks", 0f, 64, 16),
    LEAK_PINK("Pink Leak", "Light Leaks", 0f, 64, 16),
    LEAK_COOL("Cool Leak", "Light Leaks", 0f, 64, 16)
}

/**
 * Creates crisp, repeatable bitmap materials using Android Canvas primitives.
 * `tileSize` controls repeat spacing; rotation and opacity are applied at render time.
 */
class MaterialGenerator private constructor() {
    companion object {
    fun generate(preset: MaterialPreset, width: Int, height: Int, tileSize: Int = 64,
                 rotationDegrees: Float = preset.defaultAngle, opacity: Int = 100): Bitmap {
        val w = width.coerceIn(1, 8192); val h = height.coerceIn(1, 8192)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(out)
        val alpha = (opacity.coerceIn(0, 100) * 255 / 100)
        if (preset == MaterialPreset.PAPER_TORN_WHITE || preset == MaterialPreset.PAPER_TORN_KRAFT || preset == MaterialPreset.PAPER_TORN_BLACK) {
            // Full-canvas overlay: the Scale slider sets the border width; rotation tilts the whole frame (drawn oversized so no corner goes bare).
            drawTornFrame(outCanvas, w, h, alpha, tileSize.coerceIn(8, 512) * 1.6f, preset, rotationDegrees)
            return out
        }
        if (preset == MaterialPreset.FOG_BOTTOM || preset == MaterialPreset.FOG_TOP || preset == MaterialPreset.FOG_EDGES) {
            drawFog(outCanvas, w, h, alpha, tileSize.coerceIn(8, 512), preset)
            return out
        }
        if (preset == MaterialPreset.LEAK_WARM || preset == MaterialPreset.LEAK_PINK || preset == MaterialPreset.LEAK_COOL) {
            drawLightLeak(outCanvas, w, h, alpha, tileSize.coerceIn(8, 512), preset)
            return out
        }
        val edge = tornEdgeInfo(preset)
        if (edge != null) {
            drawTornSide(outCanvas, w, h, alpha, tileSize.coerceIn(8, 512) * 1.6f, edge.first, edge.second)
            return out
        }
        if (preset == MaterialPreset.TAPE_MASKING || preset == MaterialPreset.TAPE_WASHI || preset == MaterialPreset.TAPE_CLEAR) {
            drawTapeCorners(outCanvas, w, h, alpha, tileSize.coerceIn(8, 512) * 2.4f, preset)
            return out
        }
        if (preset == MaterialPreset.SPEED_LINES) {
            drawSpeedLines(outCanvas, w, h, alpha, tileSize.coerceIn(16, 512), rotationDegrees)
            return out
        }
        val tileSide = ((tileSize.coerceIn(8, 512) / 8) * 8).coerceAtLeast(8)
        val tile = Bitmap.createBitmap(tileSide, tileSide, Bitmap.Config.ARGB_8888)
        drawTile(tile, preset, tileSide)
        val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.alpha = alpha; this.shader = shader; isFilterBitmap = false }
        val save = outCanvas.save()
        outCanvas.rotate(rotationDegrees, w / 2f, h / 2f)
        val halfDiag = hypot(w.toDouble(), h.toDouble()).toFloat() / 2f + tileSide
        outCanvas.drawRect(w / 2f - halfDiag, h / 2f - halfDiag, w / 2f + halfDiag, h / 2f + halfDiag, p)
        outCanvas.restoreToCount(save)
        p.shader = null
        tile.recycle()
        return out
    }

    private fun drawTile(bitmap: Bitmap, preset: MaterialPreset, s: Int) {
        val c = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        when (preset) {
            MaterialPreset.DOT_FINE, MaterialPreset.DOT_MEDIUM, MaterialPreset.DOT_COARSE -> {
                // Eight equal intervals per tile guarantee a seamless repeat boundary.
                val spacing = max(2f, s / 8f)
                val radius = when (preset) { MaterialPreset.DOT_FINE -> spacing * .13f; MaterialPreset.DOT_MEDIUM -> spacing * .22f; else -> spacing * .32f }
                p.color = Color.BLACK
                var y = -s.toFloat()
                while (y <= s * 2f) { var x = -s.toFloat(); while (x <= s * 2f) { c.drawCircle(x, y, radius, p); x += spacing }; y += spacing }
            }
            MaterialPreset.LINE_HORIZONTAL, MaterialPreset.LINE_VERTICAL, MaterialPreset.LINE_DIAGONAL -> {
                p.color = Color.BLACK; p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, s / 96f)
                val gap = max(2f, s / 8f); var y = -s.toFloat()
                while (y <= s * 2f) { c.drawLine(-s.toFloat(), y, s * 2f, y, p); y += gap }
            }
            MaterialPreset.CROSS_HATCH -> {
                p.color = Color.BLACK; p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, s / 110f)
                val gap = max(2f, s / 8f); var k = -s.toFloat()
                while (k <= s * 2f) { c.drawLine(k, 0f, k - s, s.toFloat(), p); c.drawLine(k, 0f, k + s, s.toFloat(), p); k += gap }
            }
            MaterialPreset.CHECKERBOARD -> {
                val cell = max(4, s / 4); c.drawColor(Color.rgb(238, 238, 238))
                p.color = Color.rgb(75, 75, 75)
                for (y in 0 until s step cell) for (x in 0 until s step cell) if (((x / cell) + (y / cell)) % 2 == 0) c.drawRect(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat(), p)
            }
            MaterialPreset.GINGHAM -> {
                c.drawColor(Color.rgb(250, 246, 239)); val stripe = max(2, s / 8)
                p.color = Color.argb(75, 190, 55, 75); for (x in 0 until s step stripe) c.drawRect(x.toFloat(), 0f, x + stripe / 2f, s.toFloat(), p)
                p.color = Color.argb(65, 65, 105, 170); for (y in 0 until s step stripe) c.drawRect(0f, y.toFloat(), s.toFloat(), y + stripe / 2f, p)
            }
            MaterialPreset.POLKA_DOTS -> {
                c.drawColor(Color.rgb(250, 247, 239)); p.color = Color.rgb(205, 65, 75)
                val gap = max(4f, s / 4f); var y = gap / 2f
                while (y < s) { var x = gap / 2f; while (x < s) { c.drawCircle(x, y, gap * .16f, p); x += gap }; y += gap }
            }
            MaterialPreset.HEXAGON -> {
                c.drawColor(Color.rgb(246, 248, 250)); p.color = Color.rgb(100, 115, 130); p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, s / 100f)
                val step = max(4, s / 4); val r = step * .48f
                var row = -4; var y = -step.toFloat()
                while (y <= s + step) { var x = -step.toFloat() + if (row % 2 == 0) 0f else step / 2f; while (x <= s + step) { val path = Path(); for (i in 0..6) { val a = Math.toRadians((60 * i).toDouble()); val px = x + r * cos(a).toFloat(); val py = y + r * sin(a).toFloat(); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }; c.drawPath(path, p); x += step }; y += step; row++ }
            }
            MaterialPreset.PAPER_NOISE -> {
                // Periodic low-frequency noise: interpolation wraps at all four tile edges.
                val random = Random(8128)
                val gridSize = 8
                val noise = IntArray(gridSize * gridSize) { random.nextInt(-7, 8) }
                fun sample(xx: Int, yy: Int) = noise[(yy % gridSize) * gridSize + (xx % gridSize)].toFloat()
                val pixels = IntArray(s * s)
                for (y in 0 until s) for (x in 0 until s) {
                    val gx = x.toFloat() * gridSize / s; val gy = y.toFloat() * gridSize / s
                    val ix = gx.toInt(); val iy = gy.toInt(); val fx = gx - ix; val fy = gy - iy
                    val top = sample(ix, iy) * (1f - fx) + sample(ix + 1, iy) * fx
                    val bottom = sample(ix, iy + 1) * (1f - fx) + sample(ix + 1, iy + 1) * fx
                    val grain = random.nextInt(-2, 3)
                    val n = (top * (1f - fy) + bottom * fy).toInt() + grain
                    pixels[y * s + x] = Color.rgb((244 + n).coerceIn(0, 255), (239 + n).coerceIn(0, 255), (226 + n).coerceIn(0, 255))
                }
                bitmap.setPixels(pixels, 0, s, 0, 0, s, s)
            }
            MaterialPreset.TRIANGLES -> {
                val n = 4; val cell = s / n.toFloat(); c.drawColor(Color.rgb(238, 243, 249)); val path = Path()
                for (j in 0 until n) for (i in 0 until n) {
                    val x = i * cell; val y = j * cell
                    p.color = if ((i + j) % 2 == 0) Color.rgb(117, 150, 196) else Color.rgb(170, 193, 224)
                    path.rewind(); path.moveTo(x, y + cell); path.lineTo(x + cell / 2f, y); path.lineTo(x + cell, y + cell); path.close(); c.drawPath(path, p)
                }
            }
            MaterialPreset.ARGYLE -> {
                c.drawColor(Color.rgb(237, 232, 220)); val cell = s / 2f; val path = Path()
                for (j in 0 until 2) for (i in 0 until 2) {
                    val cx = i * cell + cell / 2f; val cy = j * cell + cell / 2f
                    p.color = if ((i + j) % 2 == 0) Color.rgb(150, 62, 78) else Color.rgb(64, 92, 130)
                    path.rewind(); path.moveTo(cx, cy - cell / 2f); path.lineTo(cx + cell / 2f, cy); path.lineTo(cx, cy + cell / 2f); path.lineTo(cx - cell / 2f, cy); path.close(); c.drawPath(path, p)
                }
                p.style = Paint.Style.STROKE; p.color = Color.argb(150, 250, 246, 235); p.strokeWidth = max(1f, s / 64f)
                c.drawLine(0f, 0f, s.toFloat(), s.toFloat(), p); c.drawLine(s.toFloat(), 0f, 0f, s.toFloat(), p)
            }
            MaterialPreset.WAVES -> {
                c.drawColor(Color.rgb(232, 243, 250)); p.style = Paint.Style.STROKE; p.color = Color.rgb(70, 130, 185); p.strokeWidth = max(1.5f, s / 48f)
                val gap = s / 4f; val amp = gap * .28f; val step = s / 32f; val path = Path()
                for (r in -1..5) {
                    path.rewind(); var x = -step * 2f; var first = true
                    while (x <= s + step * 2f) { val y = r * gap + amp * sin(4.0 * PI * x / s).toFloat(); if (first) { path.moveTo(x, y); first = false } else path.lineTo(x, y); x += step }
                    c.drawPath(path, p)
                }
            }
            MaterialPreset.ZIGZAG -> {
                c.drawColor(Color.rgb(250, 244, 232)); p.style = Paint.Style.STROKE; p.color = Color.rgb(205, 90, 70); p.strokeWidth = max(1.5f, s / 48f)
                p.strokeJoin = Paint.Join.MITER
                val gap = s / 4f; val amp = gap * .4f; val seg = s / 8f; val path = Path()
                for (r in -1..5) {
                    path.rewind()
                    for (k in -1..9) { val x = k * seg; val y = r * gap + if (k % 2 == 0) 0f else amp; if (k == -1) path.moveTo(x, y) else path.lineTo(x, y) }
                    c.drawPath(path, p)
                }
            }
            MaterialPreset.SCALES -> {
                val r = s / 4f; val bg = Color.rgb(226, 240, 238); c.drawColor(bg)
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg; style = Paint.Style.FILL }
                p.style = Paint.Style.STROKE; p.color = Color.rgb(60, 130, 130); p.strokeWidth = max(1f, s / 64f)
                for (row in -2..10) {
                    val y = row * r; val off = if (row % 2 == 0) 0f else r
                    for (i in -1..4) { val x = i * 2f * r + off; c.drawCircle(x, y, r, fill); c.drawCircle(x, y, r, p) }
                }
            }
            MaterialPreset.PINSTRIPE -> {
                c.drawColor(Color.rgb(32, 38, 56)); p.style = Paint.Style.STROKE; p.color = Color.argb(190, 200, 210, 235); p.strokeWidth = max(1f, s / 128f)
                val gap = s / 8f; var x = gap / 2f
                while (x < s) { c.drawLine(x, 0f, x, s.toFloat(), p); x += gap }
            }
            MaterialPreset.AWNING -> {
                c.drawColor(Color.rgb(250, 244, 232)); p.color = Color.rgb(196, 62, 62); val w = s / 4f
                for (i in 0 until 4 step 2) c.drawRect(i * w, 0f, (i + 1) * w, s.toFloat(), p)
            }
            MaterialPreset.STARFIELD -> {
                c.drawColor(Color.rgb(8, 12, 30)); val rnd = Random(2024); val u = s / 128f
                repeat(36) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = (0.5f + rnd.nextFloat() * 1.4f) * u * 1.4f
                    p.color = Color.argb(120 + rnd.nextInt(135), 255, 255, 255 - rnd.nextInt(40))
                    for (dx in -1..1) for (dy in -1..1) c.drawCircle(x + dx * s, y + dy * s, r, p)
                }
            }
            MaterialPreset.SPARKLES -> {
                val rnd = Random(77); val path = Path(); p.color = Color.rgb(255, 232, 150)
                repeat(7) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = s * (0.04f + rnd.nextFloat() * 0.05f)
                    for (dx in -1..1) for (dy in -1..1) {
                        val cx = x + dx * s; val cy = y + dy * s
                        path.rewind(); path.moveTo(cx, cy - r); path.quadTo(cx, cy, cx + r, cy); path.quadTo(cx, cy, cx, cy + r)
                        path.quadTo(cx, cy, cx - r, cy); path.quadTo(cx, cy, cx, cy - r); path.close(); c.drawPath(path, p)
                    }
                }
            }
            MaterialPreset.SPACE_GRID -> {
                c.drawColor(Color.rgb(8, 12, 28)); p.style = Paint.Style.STROKE; p.color = Color.argb(150, 70, 200, 255); p.strokeWidth = max(1f, s / 96f)
                val g = s / 4f
                for (i in 0..4) { c.drawLine(i * g, 0f, i * g, s.toFloat(), p); c.drawLine(0f, i * g, s.toFloat(), i * g, p) }
                p.style = Paint.Style.FILL; p.color = Color.rgb(160, 230, 255)
                for (i in 0 until 4) for (j in 0 until 4) c.drawCircle(i * g, j * g, max(1.2f, s / 60f), p)
            }
            MaterialPreset.FROSTED_GLASS -> {
                // Translucent, periodic noise: reads as sand-blasted glass over whatever is underneath.
                val random = Random(311); val gridSize = 16
                val noise = IntArray(gridSize * gridSize) { random.nextInt(-30, 31) }
                fun sample(xx: Int, yy: Int) = noise[(yy % gridSize) * gridSize + (xx % gridSize)].toFloat()
                val pixels = IntArray(s * s)
                for (y in 0 until s) for (x in 0 until s) {
                    val gx = x.toFloat() * gridSize / s; val gy = y.toFloat() * gridSize / s
                    val ix = gx.toInt(); val iy = gy.toInt(); val fx = gx - ix; val fy = gy - iy
                    val top = sample(ix, iy) * (1f - fx) + sample(ix + 1, iy) * fx
                    val bottom = sample(ix, iy + 1) * (1f - fx) + sample(ix + 1, iy + 1) * fx
                    val n = (top * (1f - fy) + bottom * fy).toInt() + random.nextInt(-14, 15)
                    pixels[y * s + x] = Color.argb((110 + n).coerceIn(30, 220), 232, 244, 255)
                }
                bitmap.setPixels(pixels, 0, s, 0, 0, s, s)
            }
            MaterialPreset.GLASS_HAMMERED, MaterialPreset.GLASS_FROST -> {
                // Embossed textured glass: tileable ridged noise (domain-warped so it looks organic) becomes a height map,
                // lit from the top-left. Highlights and shadows are translucent so the picture shows through.
                val frost = preset == MaterialPreset.GLASS_FROST
                val seed = if (frost) 9191 else 7373
                fun field(cells: Int, sd: Int): FloatArray {
                    val rnd = Random(sd); val g = FloatArray(cells * cells) { rnd.nextFloat() }
                    val out = FloatArray(s * s)
                    for (y in 0 until s) {
                        val gy = y.toFloat() * cells / s; val iy = gy.toInt(); var fy = gy - iy; fy = fy * fy * (3f - 2f * fy); val y1 = (iy + 1) % cells
                        for (x in 0 until s) {
                            val gx = x.toFloat() * cells / s; val ix = gx.toInt(); var fx = gx - ix; fx = fx * fx * (3f - 2f * fx); val x1 = (ix + 1) % cells
                            val a = g[iy * cells + ix]; val b = g[iy * cells + x1]; val c0 = g[y1 * cells + ix]; val d = g[y1 * cells + x1]
                            val top = a + (b - a) * fx; val bot = c0 + (d - c0) * fx
                            out[y * s + x] = top + (bot - top) * fy
                        }
                    }
                    return out
                }
                val wx = field(5, seed + 5); val wy = field(5, seed + 6)
                val warpAmp = s * if (frost) .08f else .12f
                fun ridged(cells: Int, sd: Int, amp: Float): FloatArray {
                    val f0 = field(cells, sd)
                    return FloatArray(s * s) { i ->
                        val x = i % s; val y = i / s
                        val sx = (((x + (wx[i] - .5f) * amp).toInt() % s) + s) % s
                        val sy = (((y + (wy[i] - .5f) * amp).toInt() % s) + s) % s
                        1f - abs(2f * f0[sy * s + sx] - 1f)
                    }
                }
                val ra = ridged(if (frost) 26 else 13, seed, warpAmp); val rb = ridged(if (frost) 56 else 29, seed + 1, warpAmp * .7f)
                var hgt = FloatArray(s * s) { ra[it] * .55f + rb[it] * .45f }
                repeat(2) {   // wrap-around smoothing keeps the tile seamless
                    val src = hgt
                    hgt = FloatArray(s * s) { i ->
                        val x = i % s; val y = i / s
                        (src[i] * 2f + src[y * s + (x + 1) % s] + src[y * s + (x + s - 1) % s] + src[((y + 1) % s) * s + x] + src[((y + s - 1) % s) * s + x]) / 6f
                    }
                }
                val neutral = if (frost) intArrayOf(225, 236, 244) else intArrayOf(190, 205, 215)
                val shadow = if (frost) intArrayOf(140, 165, 188) else intArrayOf(92, 112, 130)
                val baseA = if (frost) 85 else 95
                val strength = s / 30f
                val pixels = IntArray(s * s)
                for (y in 0 until s) for (x in 0 until s) {
                    val dx = hgt[y * s + (x + 1) % s] - hgt[y * s + (x + s - 1) % s]
                    val dy = hgt[((y + 1) % s) * s + x] - hgt[((y + s - 1) % s) * s + x]
                    val l = (-(dx + dy) * strength).coerceIn(-1f, 1f)
                    val r: Int; val g: Int; val b: Int
                    if (l >= 0f) { r = (neutral[0] + (255 - neutral[0]) * l).toInt(); g = (neutral[1] + (255 - neutral[1]) * l).toInt(); b = (neutral[2] + (255 - neutral[2]) * l).toInt() }
                    else { val k = -l; r = (neutral[0] + (shadow[0] - neutral[0]) * k).toInt(); g = (neutral[1] + (shadow[1] - neutral[1]) * k).toInt(); b = (neutral[2] + (shadow[2] - neutral[2]) * k).toInt() }
                    pixels[y * s + x] = Color.argb((baseA + abs(l) * 110f).toInt().coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
                }
                bitmap.setPixels(pixels, 0, s, 0, 0, s, s)
            }
            MaterialPreset.GLASS_BLOCKS -> {
                val n = 2; val cell = s / n.toFloat(); val m = max(1f, cell * .05f); val path = Path()
                for (j in 0 until n) for (i in 0 until n) {
                    val x0 = i * cell + m; val y0 = j * cell + m; val x1 = (i + 1) * cell - m; val y1 = (j + 1) * cell - m
                    val w = x1 - x0; val h = y1 - y0
                    p.style = Paint.Style.FILL; p.color = Color.argb(70, 190, 225, 245); c.drawRect(x0, y0, x1, y1, p)
                    p.color = Color.argb(95, 255, 255, 255)
                    path.rewind(); path.moveTo(x0, y0 + h * .55f); path.lineTo(x0 + w * .55f, y0); path.lineTo(x0 + w * .7f, y0); path.lineTo(x0, y0 + h * .7f); path.close(); c.drawPath(path, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, s / 64f)
                    p.color = Color.argb(210, 255, 255, 255); c.drawLine(x0, y0, x1, y0, p); c.drawLine(x0, y0, x0, y1, p)
                    p.color = Color.argb(130, 60, 100, 130); c.drawLine(x0, y1, x1, y1, p); c.drawLine(x1, y0, x1, y1, p)
                }
            }
            MaterialPreset.RAIN_DROPS -> {
                c.drawColor(Color.argb(40, 170, 200, 225)); val rnd = Random(905)
                repeat(14) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = s * (0.03f + rnd.nextFloat() * 0.04f)
                    for (dx in -1..1) for (dy in -1..1) {
                        val cx = x + dx * s; val cy = y + dy * s
                        p.style = Paint.Style.FILL; p.color = Color.argb(45, 200, 225, 245); c.drawCircle(cx, cy, r, p)
                        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, r * .18f); p.color = Color.argb(95, 40, 70, 100); c.drawCircle(cx + r * .08f, cy + r * .1f, r, p)
                        p.style = Paint.Style.FILL; p.color = Color.argb(225, 255, 255, 255); c.drawCircle(cx - r * .35f, cy - r * .4f, r * .22f, p)
                    }
                }
            }
            MaterialPreset.REEDED_GLASS -> {
                val count = 16; val w = s / count.toFloat()
                val colors = intArrayOf(Color.argb(30, 90, 140, 180), Color.argb(135, 255, 255, 255), Color.argb(30, 90, 140, 180))
                for (i in 0 until count) {
                    val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(i * w, 0f, (i + 1) * w, 0f, colors, floatArrayOf(0f, .35f, 1f), Shader.TileMode.CLAMP) }
                    c.drawRect(i * w, 0f, (i + 1) * w, s.toFloat(), stripe)
                }
            }
            MaterialPreset.LEADED_GLASS -> {
                c.drawColor(Color.argb(60, 200, 225, 245)); p.style = Paint.Style.STROKE; p.color = Color.rgb(70, 75, 85); p.strokeWidth = max(2f, s / 40f)
                val cell = s / 2f
                for (k in -2..4) { c.drawLine(k * cell, 0f, k * cell + s, s.toFloat(), p); c.drawLine(k * cell, 0f, k * cell - s, s.toFloat(), p) }
            }
            MaterialPreset.STAINED_GLASS -> {
                val n = 4; val cell = s / n.toFloat()
                val palette = intArrayOf(Color.argb(215, 200, 60, 60), Color.argb(215, 50, 100, 190), Color.argb(215, 230, 170, 40), Color.argb(215, 50, 150, 90), Color.argb(215, 130, 70, 160))
                for (j in 0 until n) for (i in 0 until n) {
                    p.style = Paint.Style.FILL; p.color = palette[(i * 2 + j * 3) % palette.size]; c.drawRect(i * cell, j * cell, (i + 1) * cell, (j + 1) * cell, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, s / 96f); p.color = Color.argb(95, 255, 255, 255)
                    c.drawLine(i * cell + cell * .18f, j * cell + cell * .5f, i * cell + cell * .5f, j * cell + cell * .18f, p)
                }
                p.style = Paint.Style.STROKE; p.strokeWidth = max(2f, s / 32f); p.color = Color.rgb(35, 35, 40)
                for (k in 0..n) { c.drawLine(k * cell, 0f, k * cell, s.toFloat(), p); c.drawLine(0f, k * cell, s.toFloat(), k * cell, p) }
            }
            MaterialPreset.CLOUDS_SOFT, MaterialPreset.CLOUDS_MIST, MaterialPreset.CLOUDS_SKY, MaterialPreset.CLOUDS_STORM, MaterialPreset.CLOUDS_SUNSET -> {
                val f = cloudField(s, 5150 + preset.ordinal); val shade = cloudField(s, 8800 + preset.ordinal)
                // Thresholds decide how much of the tile is cloud; the rest is clear (overlays) or background (opaque skies).
                val lo: Float; val hi: Float
                when (preset) { MaterialPreset.CLOUDS_MIST -> { lo = .25f; hi = .9f }; MaterialPreset.CLOUDS_STORM -> { lo = .35f; hi = .7f }; MaterialPreset.CLOUDS_SOFT -> { lo = .42f; hi = .78f }; else -> { lo = .45f; hi = .75f } }
                fun mix(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt().coerceIn(0, 255)
                val pixels = IntArray(s * s)
                for (i in pixels.indices) {
                    val t = ((f[i] - lo) / (hi - lo)).coerceIn(0f, 1f); val d = t * t * (3f - 2f * t)
                    val under = ((shade[i] - .3f) / .5f).coerceIn(0f, 1f) * .6f + (1f - d) * .3f
                    pixels[i] = when (preset) {
                        MaterialPreset.CLOUDS_SOFT, MaterialPreset.CLOUDS_MIST -> {
                            val k = (1f - d) * .7f; val maxA = if (preset == MaterialPreset.CLOUDS_MIST) 110 else 235
                            Color.argb((d * maxA).toInt(), mix(255, 196, k), mix(255, 210, k), mix(255, 228, k))
                        }
                        else -> {
                            val bg: Triple<Int, Int, Int>; val light: Triple<Int, Int, Int>; val dark: Triple<Int, Int, Int>
                            when (preset) {
                                MaterialPreset.CLOUDS_STORM -> { bg = Triple(58, 64, 78); light = Triple(150, 156, 170); dark = Triple(46, 50, 62) }
                                MaterialPreset.CLOUDS_SUNSET -> { bg = Triple(58, 42, 102); light = Triple(255, 196, 140); dark = Triple(176, 84, 122) }
                                else -> { bg = Triple(104, 170, 236); light = Triple(255, 255, 255); dark = Triple(186, 204, 230) }
                            }
                            val cr = mix(light.first, dark.first, under); val cg = mix(light.second, dark.second, under); val cb = mix(light.third, dark.third, under)
                            Color.rgb(mix(bg.first, cr, d), mix(bg.second, cg, d), mix(bg.third, cb, d))
                        }
                    }
                }
                bitmap.setPixels(pixels, 0, s, 0, 0, s, s)
            }
            MaterialPreset.CLOUDS_CARTOON -> {
                c.drawColor(Color.rgb(120, 190, 245)); val u = s * .1f
                fun puff(cx: Float, cy: Float, color: Int) {
                    p.style = Paint.Style.FILL; p.color = color
                    c.drawCircle(cx - 1.5f * u, cy + .1f * u, .7f * u, p); c.drawCircle(cx - .6f * u, cy - .4f * u, .95f * u, p)
                    c.drawCircle(cx + .5f * u, cy - .2f * u, .85f * u, p); c.drawCircle(cx + 1.4f * u, cy + .15f * u, .65f * u, p)
                    c.drawRect(cx - 1.5f * u, cy + .1f * u, cx + 1.4f * u, cy + .8f * u, p)
                }
                val spots = listOf(.25f to .28f, .72f to .55f, .3f to .86f)
                for ((px, py) in spots) for (dx in -1..1) for (dy in -1..1) {
                    val cx = px * s + dx * s; val cy = py * s + dy * s
                    puff(cx, cy + .12f * u, Color.rgb(196, 220, 244)); puff(cx, cy, Color.WHITE)
                }
            }
            MaterialPreset.NIGHT_SKY, MaterialPreset.NIGHT_STARS_CLEAR -> {
                if (preset == MaterialPreset.NIGHT_SKY) {
                    val f = cloudField(s, 6060)
                    bitmap.setPixels(IntArray(s * s) { i -> val t = ((f[i] - .35f) / .4f).coerceIn(0f, 1f); Color.rgb((6 + 30 * t).toInt(), (9 + 34 * t).toInt(), (24 + 80 * t).toInt()) }, 0, s, 0, 0, s, s)
                }
                val rnd = Random(606); val u = s / 128f
                p.style = Paint.Style.FILL
                repeat(90) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = (0.35f + rnd.nextFloat() * 0.9f) * u
                    p.color = Color.argb(90 + rnd.nextInt(165), 255, 255, 255 - rnd.nextInt(50))
                    for (dx in -1..1) for (dy in -1..1) c.drawCircle(x + dx * s, y + dy * s, r, p)
                }
                repeat(7) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = (1.6f + rnd.nextFloat() * 1.2f) * u
                    for (dx in -1..1) for (dy in -1..1) {
                        val cx = x + dx * s; val cy = y + dy * s
                        p.style = Paint.Style.FILL
                        p.color = Color.argb(28, 200, 220, 255); c.drawCircle(cx, cy, r * 4f, p)
                        p.color = Color.argb(55, 200, 220, 255); c.drawCircle(cx, cy, r * 2.2f, p)
                        p.color = Color.WHITE; c.drawCircle(cx, cy, r, p)
                        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, u * .5f); p.color = Color.argb(170, 255, 255, 255)
                        c.drawLine(cx - r * 5f, cy, cx + r * 5f, cy, p); c.drawLine(cx, cy - r * 5f, cx, cy + r * 5f, p)
                    }
                }
            }
            MaterialPreset.SMOKE_WHITE, MaterialPreset.SMOKE_DARK, MaterialPreset.SMOKE_VIOLET -> {
                // Ridged noise with a horizontal domain warp: thin curling filaments, squeezed into vertical wisps.
                val f = cloudField(s, 3300 + preset.ordinal); val g = cloudField(s, 3900 + preset.ordinal); val warp = cloudField(s, 4400 + preset.ordinal)
                val (cr, cg, cb) = when (preset) { MaterialPreset.SMOKE_DARK -> Triple(28, 28, 34); MaterialPreset.SMOKE_VIOLET -> Triple(170, 110, 230); else -> Triple(230, 232, 238) }
                val pixels = IntArray(s * s)
                for (y in 0 until s) for (x in 0 until s) {
                    val wx = ((warp[y * s + x] - .5f) * .5f * s).toInt()
                    val v = f[y * s + Math.floorMod(x * 2 + wx, s)]
                    val r = 1f - abs(2f * v - 1f)
                    val t = ((r - .72f) / .28f).coerceIn(0f, 1f); val fil = t * t * (3f - 2f * t)
                    val mask = ((g[y * s + x] - .3f) / .45f).coerceIn(0f, 1f)
                    pixels[y * s + x] = Color.argb((((fil * .8f + .12f) * mask).coerceIn(0f, 1f) * 235).toInt(), cr, cg, cb)
                }
                bitmap.setPixels(pixels, 0, s, 0, 0, s, s)
            }
            MaterialPreset.GLITTER_GOLD, MaterialPreset.GLITTER_SILVER, MaterialPreset.GLITTER_HOLO -> {
                val rnd = Random(1717 + preset.ordinal); val u = max(.6f, s / 128f); val hsv = FloatArray(3)
                fun speck(a: Int): Int = when (preset) {
                    MaterialPreset.GLITTER_GOLD -> Color.argb(a, 255, 205 + rnd.nextInt(50), 90 + rnd.nextInt(110))
                    MaterialPreset.GLITTER_SILVER -> { val v = 215 + rnd.nextInt(41); Color.argb(a, v, v, 245 + rnd.nextInt(11)) }
                    else -> { hsv[0] = rnd.nextFloat() * 360f; hsv[1] = .35f; hsv[2] = 1f; (a shl 24) or (Color.HSVToColor(hsv) and 0xFFFFFF) }
                }
                p.style = Paint.Style.FILL
                repeat((s * s / 90).coerceAtLeast(30)) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = (.35f + rnd.nextFloat()) * u
                    p.color = speck(120 + rnd.nextInt(136))
                    for (dx in -1..1) for (dy in -1..1) c.drawCircle(x + dx * s, y + dy * s, r, p)
                }
                val path = Path()
                repeat((s * s / 1400).coerceAtLeast(6)) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = (2.2f + rnd.nextFloat() * 2f) * u
                    p.color = speck(255)
                    for (dx in -1..1) for (dy in -1..1) {
                        val cx = x + dx * s; val cy = y + dy * s
                        path.rewind(); path.moveTo(cx, cy - r); path.quadTo(cx, cy, cx + r, cy); path.quadTo(cx, cy, cx, cy + r)
                        path.quadTo(cx, cy, cx - r, cy); path.quadTo(cx, cy, cx, cy - r); path.close(); c.drawPath(path, p)
                    }
                }
            }
            MaterialPreset.SPARKS -> {
                val rnd = Random(2828); val u = max(.6f, s / 128f)
                p.strokeCap = Paint.Cap.ROUND
                repeat(36) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = (.6f + rnd.nextFloat() * 1.4f) * u
                    val len = r * (3f + rnd.nextFloat() * 5f); val ang = -(.9f + rnd.nextFloat() * .5f)
                    val ex = cos(ang) * len; val ey = sin(ang) * len
                    for (dx in -1..1) for (dy in -1..1) {
                        val cx = x + dx * s; val cy = y + dy * s
                        p.style = Paint.Style.FILL; p.color = Color.argb(35, 255, 150, 40); c.drawCircle(cx, cy, r * 3.2f, p)
                        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, r * .9f); p.color = Color.argb(150, 255, 170, 60); c.drawLine(cx, cy, cx + ex, cy + ey, p)
                        p.style = Paint.Style.FILL; p.color = Color.argb(255, 255, 235, 170); c.drawCircle(cx, cy, r, p)
                    }
                }
            }
            MaterialPreset.BOKEH_WARM, MaterialPreset.BOKEH_COOL -> {
                val rnd = Random(4141 + preset.ordinal)
                val palette = if (preset == MaterialPreset.BOKEH_WARM) intArrayOf(Color.rgb(255, 225, 170), Color.rgb(255, 190, 120), Color.rgb(255, 160, 140))
                else intArrayOf(Color.rgb(170, 210, 255), Color.rgb(200, 175, 255), Color.rgb(160, 240, 235))
                fun withAlpha(col: Int, a: Int) = Color.argb(a, Color.red(col), Color.green(col), Color.blue(col))
                repeat(16) {
                    val x = rnd.nextFloat() * s; val y = rnd.nextFloat() * s; val r = s * (.035f + rnd.nextFloat() * .075f)
                    val col = palette[rnd.nextInt(palette.size)]; val aFill = 38 + rnd.nextInt(40); val aRim = 90 + rnd.nextInt(80)
                    for (dx in -1..1) for (dy in -1..1) {
                        val cx = x + dx * s; val cy = y + dy * s
                        p.style = Paint.Style.FILL; p.color = withAlpha(col, aFill); c.drawCircle(cx, cy, r, p)
                        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, r * .07f); p.color = withAlpha(col, aRim); c.drawCircle(cx, cy, r, p)
                    }
                }
            }
            MaterialPreset.SPEED_LINES, MaterialPreset.PAPER_TORN_WHITE, MaterialPreset.PAPER_TORN_KRAFT, MaterialPreset.PAPER_TORN_BLACK,
            MaterialPreset.EDGE_TOP_WHITE, MaterialPreset.EDGE_RIGHT_WHITE, MaterialPreset.EDGE_BOTTOM_WHITE, MaterialPreset.EDGE_LEFT_WHITE,
            MaterialPreset.EDGE_TOP_KRAFT, MaterialPreset.EDGE_RIGHT_KRAFT, MaterialPreset.EDGE_BOTTOM_KRAFT, MaterialPreset.EDGE_LEFT_KRAFT,
            MaterialPreset.TAPE_MASKING, MaterialPreset.TAPE_WASHI, MaterialPreset.TAPE_CLEAR,
            MaterialPreset.FOG_BOTTOM, MaterialPreset.FOG_TOP, MaterialPreset.FOG_EDGES,
            MaterialPreset.LEAK_WARM, MaterialPreset.LEAK_PINK, MaterialPreset.LEAK_COOL -> Unit
        }
    }

    /**
     * Torn-paper frame with an uneven opening, like a sheet ripped open: each side sits at its own depth, the edge wanders
     * with large waves plus sudden steps and fine fibrous jitter, a lighter paper-fibre lip shows along the tear, and a soft
     * shadow falls into the opening. Scale sets the border depth; the tear pattern is fixed so preview and final match.
     */
    private fun drawTornFrame(c: Canvas, w: Int, h: Int, alpha: Int, borderRaw: Float, preset: MaterialPreset, rotation: Float = 0f) {
        val base = when (preset) { MaterialPreset.PAPER_TORN_KRAFT -> Color.rgb(196, 160, 112); MaterialPreset.PAPER_TORN_BLACK -> Color.rgb(34, 34, 38); else -> Color.rgb(246, 243, 236) }
        val fiber = when (preset) { MaterialPreset.PAPER_TORN_KRAFT -> Color.rgb(236, 220, 190); MaterialPreset.PAPER_TORN_BLACK -> Color.rgb(246, 244, 238); else -> Color.WHITE }
        val rnd = Random(4242)
        val wf = w.toFloat(); val hf = h.toFloat()
        val border = borderRaw.coerceAtMost(min(wf, hf) * .40f)
        // When tilted, the outer sheet must reach past the canvas so the rotated corners stay covered.
        val pad = if (rotation % 360f == 0f) 0f else (hypot(wf.toDouble(), hf.toDouble()).toFloat() - min(wf, hf)) / 2f + 2f
        // Every side has its own depth so the opening is not a neat rectangle.
        val baseTop = border * (.55f + rnd.nextFloat() * .45f); val baseRight = border * (.55f + rnd.nextFloat() * .45f)
        val baseBottom = border * (.55f + rnd.nextFloat() * .45f); val baseLeft = border * (.55f + rnd.nextFloat() * .45f)
        val step = max(4f, border * .045f)
        class Edge(val off: FloatArray, val lip: FloatArray)
        fun edge(length: Float): Edge {
            val n = (length / step).toInt().coerceAtLeast(4) + 1
            val p1 = rnd.nextFloat() * 6.28f; val p2 = rnd.nextFloat() * 6.28f; val p3 = rnd.nextFloat() * 6.28f
            val f1 = 3.0f / n; val f2 = 9.5f / n; val f3 = 24f / n   // wave counts per side, independent of resolution
            var drift = 0f
            val raw = FloatArray(n) { i ->
                // Occasional sudden steps where the tear changes direction, slowly relaxing back.
                if (rnd.nextFloat() < .02f) drift += (rnd.nextFloat() - .5f) * border * .22f
                drift *= .97f
                border * .24f * (sin(i * f1 * 6.28f + p1) * .6f + sin(i * f2 * 6.28f + p2) * .3f + sin(i * f3 * 6.28f + p3) * .1f) +
                    drift + (rnd.nextFloat() - .5f) * border * .025f
            }
            // Light smoothing, then ease the wobble toward the corners so the four sides still meet cleanly.
            val off = FloatArray(n) { i ->
                val sm = (raw[max(0, i - 1)] + raw[i] * 2f + raw[min(n - 1, i + 1)]) / 4f
                sm * min(1f, .35f + 3f * min(i, n - 1 - i) / n)
            }
            // Fibre lip: the lighter inner paper layer showing along the tear; ragged and occasionally missing.
            val lip = FloatArray(n) { if (rnd.nextFloat() < .04f) 0f else border * (.03f + rnd.nextFloat() * .05f) }
            return Edge(off, lip)
        }
        val left0 = baseLeft; val right0 = wf - baseRight; val top0 = baseTop; val bottom0 = hf - baseBottom
        val top = edge(right0 - left0); val right = edge(bottom0 - top0); val bottom = edge(right0 - left0); val left = edge(bottom0 - top0)
        fun frame(lipScale: Float): Path {
            val path = Path().apply { fillType = Path.FillType.EVEN_ODD; addRect(-pad, -pad, wf + pad, hf + pad, Path.Direction.CW) }
            val hole = Path()
            fun o(e: Edge, i: Int) = e.off[i] + lipScale * e.lip[i]
            var n = top.off.size
            for (i in 0 until n) { val x = left0 + (right0 - left0) * i / (n - 1); val y = top0 + o(top, i); if (i == 0) hole.moveTo(x, y) else hole.lineTo(x, y) }
            n = right.off.size
            for (i in 0 until n) hole.lineTo(right0 - o(right, i), top0 + (bottom0 - top0) * i / (n - 1))
            n = bottom.off.size
            for (i in 0 until n) hole.lineTo(right0 - (right0 - left0) * i / (n - 1), bottom0 - o(bottom, i))
            n = left.off.size
            for (i in 0 until n) hole.lineTo(left0 + o(left, i), bottom0 - (bottom0 - top0) * i / (n - 1))
            hole.close(); path.addPath(hole)
            return path
        }
        val saved = c.save()
        if (pad > 0f) c.rotate(rotation, wf / 2f, hf / 2f)
        // 1) Fibre lip underneath, carrying a wide soft shadow that falls into the opening.
        val shadowR = max(3f, border * .14f)
        val lipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fiber; this.alpha = alpha; style = Paint.Style.FILL
            setShadowLayer(shadowR, border * .02f, border * .045f, Color.argb((alpha * .55f).toInt().coerceIn(0, 255), 0, 0, 0))
        }
        c.drawPath(frame(1f), lipPaint)
        lipPaint.clearShadowLayer()
        // 2) Top sheet with fine grain. A thin darker line along its edge gives the torn rim some depth.
        val tile = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        tile.setPixels(IntArray(64 * 64) { val v = rnd.nextInt(-7, 8); Color.rgb((Color.red(base) + v).coerceIn(0, 255), (Color.green(base) + v).coerceIn(0, 255), (Color.blue(base) + v).coerceIn(0, 255)) }, 0, 64, 0, 0, 64, 64)
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); this.alpha = alpha; style = Paint.Style.FILL }
        c.drawPath(frame(0f), paperPaint)
        paperPaint.shader = null; tile.recycle()
        c.restoreToCount(saved)
    }

    /** Full-canvas coloured glows from the corners/edge, meant to be set to Screen or Add. Scale sets the glow size. */
    private fun drawLightLeak(c: Canvas, w: Int, h: Int, alpha: Int, tile: Int, preset: MaterialPreset) {
        val (main, mid, second) = when (preset) {
            MaterialPreset.LEAK_PINK -> Triple(Color.rgb(255, 90, 170), Color.rgb(170, 70, 255), Color.rgb(255, 170, 210))
            MaterialPreset.LEAK_COOL -> Triple(Color.rgb(60, 200, 255), Color.rgb(90, 90, 255), Color.rgb(140, 255, 230))
            else -> Triple(Color.rgb(255, 140, 40), Color.rgb(255, 70, 70), Color.rgb(255, 215, 110))
        }
        fun col(k: Float, rgb: Int) = Color.argb((alpha * k).toInt().coerceIn(0, 255), Color.red(rgb), Color.green(rgb), Color.blue(rgb))
        val r = tile * 10f; val pos = floatArrayOf(0f, .45f, 1f)
        val glow1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.RadialGradient(0f, 0f, r, intArrayOf(col(.85f, main), col(.45f, mid), col(0f, mid)), pos, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glow1)
        val glow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.RadialGradient(w.toFloat(), h * .85f, r * .7f, intArrayOf(col(.7f, second), col(.35f, main), col(0f, main)), pos, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glow2)
        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, r * .5f, 0f, col(.5f, main), col(0f, main), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), band)
    }

    /** Full-canvas fog: wispy noise masked by a gradient (bottom / top / around the edges). Scale sets how far the fog reaches. */
    private fun drawFog(c: Canvas, w: Int, h: Int, alpha: Int, tile: Int, preset: MaterialPreset) {
        val n = 256; val f = cloudField(n, 7070)
        val noise = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        noise.setPixels(IntArray(n * n) { i -> val d = ((f[i] - .2f) / .6f).coerceIn(0f, 1f); Color.argb((255 * (.15f + .85f * d)).toInt(), 236, 241, 247) }, 0, n, 0, 0, n, n)
        val sc = max(1f, max(w, h) / 700f) * 2f
        val fogPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(android.graphics.Matrix().apply { setScale(sc, sc) }) }
            isFilterBitmap = true
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fogPaint)
        fun a(k: Float) = Color.argb((alpha * k).toInt(), 0, 0, 0)
        val mask = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }
        if (preset == MaterialPreset.FOG_EDGES) {
            val start = (1f - (tile / 256f) * .65f - .05f).coerceIn(.2f, .9f)
            mask.shader = android.graphics.RadialGradient(0f, 0f, 1f, intArrayOf(a(0f), a(0f), a(.45f), a(1f)), floatArrayOf(0f, start, (start + 1f) / 2f, 1f), Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(android.graphics.Matrix().apply { setScale(w * .7071f, h * .7071f); postTranslate(w / 2f, h / 2f) }) }
        } else {
            val depth = tile * 5f
            val colors = intArrayOf(a(1f), a(.43f), a(0f)); val pos = floatArrayOf(0f, .5f, 1f)
            mask.shader = if (preset == MaterialPreset.FOG_BOTTOM) LinearGradient(0f, h.toFloat(), 0f, h - depth, colors, pos, Shader.TileMode.CLAMP)
            else LinearGradient(0f, 0f, 0f, depth, colors, pos, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), mask)
        noise.recycle()
    }

    /** Seamless fractal value noise in 0..1 (5 octaves; every lattice wraps, so the tile repeats without seams). */
    private fun cloudField(s: Int, seed: Int): FloatArray {
        val out = FloatArray(s * s); val rnd = Random(seed)
        var amp = 1f; var total = 0f; var cells = 3
        repeat(5) {
            val grid = FloatArray(cells * cells) { rnd.nextFloat() }
            for (y in 0 until s) {
                val gy = y.toFloat() * cells / s; val iy = gy.toInt(); var fy = gy - iy; fy = fy * fy * (3f - 2f * fy)
                for (x in 0 until s) {
                    val gx = x.toFloat() * cells / s; val ix = gx.toInt(); var fx = gx - ix; fx = fx * fx * (3f - 2f * fx)
                    val x1 = (ix + 1) % cells; val y1 = (iy + 1) % cells
                    val a = grid[iy * cells + ix]; val b = grid[iy * cells + x1]; val c0 = grid[y1 * cells + ix]; val d = grid[y1 * cells + x1]
                    out[y * s + x] += ((a + (b - a) * fx) + ((c0 + (d - c0) * fx) - (a + (b - a) * fx)) * fy) * amp
                }
            }
            total += amp; amp *= .5f; cells *= 2
        }
        for (i in out.indices) out[i] /= total
        return out
    }

    /** side: 0 top, 1 right, 2 bottom, 3 left; kraft: brown paper instead of white. */
    private fun tornEdgeInfo(preset: MaterialPreset): Pair<Int, Boolean>? = when (preset) {
        MaterialPreset.EDGE_TOP_WHITE -> 0 to false; MaterialPreset.EDGE_RIGHT_WHITE -> 1 to false
        MaterialPreset.EDGE_BOTTOM_WHITE -> 2 to false; MaterialPreset.EDGE_LEFT_WHITE -> 3 to false
        MaterialPreset.EDGE_TOP_KRAFT -> 0 to true; MaterialPreset.EDGE_RIGHT_KRAFT -> 1 to true
        MaterialPreset.EDGE_BOTTOM_KRAFT -> 2 to true; MaterialPreset.EDGE_LEFT_KRAFT -> 3 to true
        else -> null
    }

    /** A paper strip along ONE canvas edge with a ripped inner edge. Drawn in local space (x along the edge, y inward), then rotated into place. */
    private fun drawTornSide(c: Canvas, w: Int, h: Int, alpha: Int, border: Float, side: Int, kraft: Boolean) {
        val base = if (kraft) Color.rgb(196, 160, 112) else Color.rgb(246, 243, 236)
        val fiber = if (kraft) Color.rgb(230, 210, 176) else Color.WHITE
        val rnd = Random(9100 + side)
        val length = if (side == 0 || side == 2) w.toFloat() else h.toFloat()
        val inset = border * .55f; val step = max(6f, border * .09f)
        val n = (length / step).toInt().coerceAtLeast(2) + 1
        val p1 = rnd.nextFloat() * 6.28f; val p2 = rnd.nextFloat() * 6.28f
        val depth = FloatArray(n) { i ->
            var v = inset + border * .2f * (sin(i * .21 + p1).toFloat() * .6f + sin(i * .07 + p2).toFloat() * .4f) + (rnd.nextFloat() - .5f) * border * .14f
            if (rnd.nextFloat() < .05f) v += border * .1f
            v
        }
        val lip = FloatArray(n) { border * (.02f + rnd.nextFloat() * .06f) }
        fun strip(lipScale: Float): Path {
            val path = Path(); val pad = border * .2f
            path.moveTo(0f, -pad)
            for (i in 0 until n) path.lineTo(length * i / (n - 1), depth[i] + lipScale * lip[i])
            path.lineTo(length, -pad); path.close()
            return path
        }
        c.save()
        when (side) {
            0 -> Unit
            1 -> { c.translate(w.toFloat(), 0f); c.rotate(90f) }
            2 -> { c.translate(w.toFloat(), h.toFloat()); c.rotate(180f) }
            else -> { c.translate(0f, h.toFloat()); c.rotate(-90f) }
        }
        val lipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fiber; this.alpha = alpha; style = Paint.Style.FILL; setShadowLayer(max(2f, border * .06f), border * .015f, border * .03f, Color.argb(110, 0, 0, 0)) }
        c.drawPath(strip(1f), lipPaint)
        val tile = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        tile.setPixels(IntArray(64 * 64) { val v = rnd.nextInt(-7, 8); Color.rgb((Color.red(base) + v).coerceIn(0, 255), (Color.green(base) + v).coerceIn(0, 255), (Color.blue(base) + v).coerceIn(0, 255)) }, 0, 64, 0, 0, 64, 64)
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); this.alpha = alpha; style = Paint.Style.FILL }
        c.drawPath(strip(0f), paperPaint)
        paperPaint.shader = null; tile.recycle()
        c.restore()
    }

    /** Four diagonal tape strips with zig-zag cut ends, one across each canvas corner. */
    private fun drawTapeCorners(c: Canvas, w: Int, h: Int, alpha: Int, len: Float, preset: MaterialPreset) {
        val wd = len * .38f; val teeth = len * .018f; val count = 6
        val (fill, edgeShadow) = when (preset) {
            MaterialPreset.TAPE_WASHI -> Color.argb(215, 244, 170, 190) to 90
            MaterialPreset.TAPE_CLEAR -> Color.argb(105, 232, 238, 245) to 55
            else -> Color.argb(205, 226, 205, 160) to 80
        }
        fun scaled(color: Int) = Color.argb(Color.alpha(color) * alpha / 255, Color.red(color), Color.green(color), Color.blue(color))
        val tape = Path().apply {
            moveTo(-len / 2f, -wd / 2f); lineTo(len / 2f, -wd / 2f)
            for (k in 0..count) lineTo(len / 2f - if (k % 2 == 0) 0f else teeth, -wd / 2f + wd * k / count)
            lineTo(-len / 2f, wd / 2f)
            for (k in count downTo 0) lineTo(-len / 2f + if (k % 2 == 0) 0f else teeth, -wd / 2f + wd * k / count)
            close()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scaled(fill); style = Paint.Style.FILL; setShadowLayer(max(2f, wd * .08f), 0f, wd * .05f, Color.argb(edgeShadow * alpha / 255, 0, 0, 0)) }
        val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(1f, wd * .07f) }
        val cx = len * .12f; val cy = len * .12f
        val corners = listOf(Triple(cx, cy, -45f), Triple(w - cx, cy, 45f), Triple(w - cx, h - cy, -45f), Triple(cx, h - cy, 45f))
        corners.forEach { (x, y, angle) ->
            c.save(); c.translate(x, y); c.rotate(angle)
            c.drawPath(tape, paint)
            c.save(); c.clipPath(tape)
            when (preset) {
                MaterialPreset.TAPE_WASHI -> { detail.color = scaled(Color.argb(150, 255, 255, 255)); var xx = -len; while (xx < len) { c.drawLine(xx, -wd, xx + wd, wd, detail); xx += wd * .6f } }
                MaterialPreset.TAPE_CLEAR -> { detail.color = scaled(Color.argb(140, 255, 255, 255)); c.drawLine(-len / 2f, -wd * .18f, len / 2f, -wd * .18f, detail) }
                else -> { detail.color = scaled(Color.argb(45, 120, 95, 50)); for (k in -2..2) c.drawLine(-len / 2f, k * wd * .17f, len / 2f, k * wd * .17f, detail) }
            }
            c.restore(); c.restore()
        }
    }

    private fun drawSpeedLines(c: Canvas, w: Int, h: Int, alpha: Int, spacing: Int, rotation: Float) {
        c.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        val cx = w / 2f; val cy = h / 2f; val radius = hypot(w.toDouble(), h.toDouble()).toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; this.alpha = alpha; style = Paint.Style.STROKE; strokeWidth = max(1f, spacing / 64f) }
        val save = c.save(); c.rotate(rotation, cx, cy)
        val count = (360f / max(2f, spacing / 5f)).toInt().coerceIn(24, 240)
        for (i in 0 until count) {
            val a = Math.toRadians((i * 360.0 / count)); val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
            val start = spacing * .8f + ((i * 37) % max(1, spacing)).toFloat()
            c.drawLine(cx + dx * start, cy + dy * start, cx + dx * radius, cy + dy * radius, p)
        }
        c.restoreToCount(save)
    }
    }
}
