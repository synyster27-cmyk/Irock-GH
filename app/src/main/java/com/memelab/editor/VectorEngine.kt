
package com.memelab.editor

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject

/** Serializable path instructions; unlike Android Path, these can be saved and reconstructed. */
sealed class VectorCommand {
    data class Move(val x: Float, val y: Float) : VectorCommand()
    data class Line(val x: Float, val y: Float) : VectorCommand()
    data class Quad(
        val cx: Float,
        val cy: Float,
        val x: Float,
        val y: Float
    ) : VectorCommand()

    data class Cubic(
        val c1x: Float,
        val c1y: Float,
        val c2x: Float,
        val c2y: Float,
        val x: Float,
        val y: Float
    ) : VectorCommand()

    object Close : VectorCommand()
}

data class VectorStyle(
    var strokeColor: Int = Color.BLACK,
    var fillColor: Int? = null,
    var strokeWidth: Float = 4f,
    var alpha: Int = 255,
    var cap: Paint.Cap = Paint.Cap.ROUND,
    var join: Paint.Join = Paint.Join.ROUND
)

class VectorObject(
    val id: String = java.util.UUID.randomUUID().toString(),
    var name: String = "Vector path",
    val commands: MutableList<VectorCommand> = mutableListOf(),
    var style: VectorStyle = VectorStyle(),
    var visible: Boolean = true
) {

    fun toPath(): Path = Path().also { path ->
        commands.forEach { command ->
            when (command) {
                is VectorCommand.Move ->
                    path.moveTo(command.x, command.y)

                is VectorCommand.Line ->
                    path.lineTo(command.x, command.y)

                is VectorCommand.Quad ->
                    path.quadTo(
                        command.cx,
                        command.cy,
                        command.x,
                        command.y
                    )

                is VectorCommand.Cubic ->
                    path.cubicTo(
                        command.c1x,
                        command.c1y,
                        command.c2x,
                        command.c2y,
                        command.x,
                        command.y
                    )

                VectorCommand.Close -> path.close()
            }
        }
    }

    fun bounds(): RectF =
        RectF().also { toPath().computeBounds(it, true) }

    private fun lerp(a: PointF, b: PointF, t: Float): PointF {
        return PointF(
            a.x + (b.x - a.x) * t,
            a.y + (b.y - a.y) * t
        )
    }

    private fun endpoint(command: VectorCommand): PointF? {
        return when (command) {
            is VectorCommand.Move -> PointF(command.x, command.y)
            is VectorCommand.Line -> PointF(command.x, command.y)
            is VectorCommand.Quad -> PointF(command.x, command.y)
            is VectorCommand.Cubic -> PointF(command.x, command.y)
            VectorCommand.Close -> null
        }
    }

    private fun getSegmentStart(index: Int): PointF? {
        var current: PointF? = null
        var contourStart: PointF? = null

        for (i in 0 until index) {
            when (val command = commands[i]) {
                is VectorCommand.Move -> {
                    current = PointF(command.x, command.y)
                    contourStart = PointF(command.x, command.y)
                }

                is VectorCommand.Line,
                is VectorCommand.Quad,
                is VectorCommand.Cubic -> {
                    current = endpoint(command)
                }

                VectorCommand.Close -> {
                    current = contourStart
                }
            }
        }

        return current
    }

    private fun pointOnSegment(
        start: PointF,
        command: VectorCommand,
        t: Float
    ): PointF {
        val u = 1f - t

        return when (command) {
            is VectorCommand.Line -> {
                PointF(
                    u * start.x + t * command.x,
                    u * start.y + t * command.y
                )
            }

            is VectorCommand.Quad -> {
                PointF(
                    u * u * start.x +
                        2f * u * t * command.cx +
                        t * t * command.x,

                    u * u * start.y +
                        2f * u * t * command.cy +
                        t * t * command.y
                )
            }

            is VectorCommand.Cubic -> {
                PointF(
                    u * u * u * start.x +
                        3f * u * u * t * command.c1x +
                        3f * u * t * t * command.c2x +
                        t * t * t * command.x,

                    u * u * u * start.y +
                        3f * u * u * t * command.c1y +
                        3f * u * t * t * command.c2y +
                        t * t * t * command.y
                )
            }

            else -> start
        }
    }

    private fun segmentLength(
        start: PointF,
        command: VectorCommand
    ): Float {
        var length = 0f
        var previous = start

        for (step in 1..24) {
            val t = step / 24f
            val point = pointOnSegment(start, command, t)

            val dx = point.x - previous.x
            val dy = point.y - previous.y

            length += kotlin.math.hypot(
                dx.toDouble(),
                dy.toDouble()
            ).toFloat()

            previous = point
        }

        return length
    }

    /**
     * Inserts an anchor into a line, quadratic curve, or cubic curve.
     * Uses De Casteljau subdivision to preserve the original curve.
     */
    private fun insertAnchor(
        segmentIndex: Int,
        fraction: Float
    ): Int? {

        if (segmentIndex !in commands.indices) return null

        val start = getSegmentStart(segmentIndex) ?: return null
        val command = commands[segmentIndex]

        val t = fraction.coerceIn(0.001f, 0.999f)

        when (command) {

            is VectorCommand.Line -> {
                val end = PointF(command.x, command.y)
                val middle = lerp(start, end, t)

                commands[segmentIndex] =
                    VectorCommand.Line(middle.x, middle.y)

                commands.add(
                    segmentIndex + 1,
                    VectorCommand.Line(end.x, end.y)
                )
            }

            is VectorCommand.Quad -> {
                val control = PointF(command.cx, command.cy)
                val end = PointF(command.x, command.y)

                val a = lerp(start, control, t)
                val b = lerp(control, end, t)
                val middle = lerp(a, b, t)

                commands[segmentIndex] =
                    VectorCommand.Quad(
                        a.x,
                        a.y,
                        middle.x,
                        middle.y
                    )

                commands.add(
                    segmentIndex + 1,
                    VectorCommand.Quad(
                        b.x,
                        b.y,
                        end.x,
                        end.y
                    )
                )
            }

            is VectorCommand.Cubic -> {
                val c1 = PointF(command.c1x, command.c1y)
                val c2 = PointF(command.c2x, command.c2y)
                val end = PointF(command.x, command.y)

                val a = lerp(start, c1, t)
                val b = lerp(c1, c2, t)
                val c = lerp(c2, end, t)

                val d = lerp(a, b, t)
                val e = lerp(b, c, t)

                val middle = lerp(d, e, t)

                commands[segmentIndex] =
                    VectorCommand.Cubic(
                        a.x, a.y,
                        d.x, d.y,
                        middle.x, middle.y
                    )

                commands.add(
                    segmentIndex + 1,
                    VectorCommand.Cubic(
                        e.x, e.y,
                        c.x, c.y,
                        end.x, end.y
                    )
                )
            }

            else -> return null
        }

        return segmentIndex
    }

    /** Inserts an anchor at the midpoint of the longest drawable segment. */
    fun addAnchorOnLongestLine(): Int? {
        var bestIndex = -1
        var bestLength = 0f

        var current: PointF? = null
        var contourStart: PointF? = null

        commands.forEachIndexed { index, command ->

            when (command) {

                is VectorCommand.Move -> {
                    current = PointF(command.x, command.y)
                    contourStart = PointF(command.x, command.y)
                }

                is VectorCommand.Line,
                is VectorCommand.Quad,
                is VectorCommand.Cubic -> {

                    val start = current

                    if (start != null) {
                        val length = segmentLength(start, command)

                        if (length > bestLength) {
                            bestLength = length
                            bestIndex = index
                        }
                    }

                    current = endpoint(command)
                }

                VectorCommand.Close -> {
                    current = contourStart
                }
            }
        }

        return if (bestIndex >= 0 && bestLength >= 1f) {
            insertAnchor(bestIndex, 0.5f)
        } else {
            null
        }
    }

    fun deleteAnchor(index: Int): Boolean {
        if (index !in commands.indices) return false

        if (
            commands[index] is VectorCommand.Close ||
            commands[index] is VectorCommand.Move
        ) {
            return false
        }

        commands.removeAt(index)
        return true
    }

    /** Converts an endpoint to a smooth cubic node. */
    fun convertAnchorToSmooth(index: Int): Boolean {
        if (index !in commands.indices) return false

        val current = commands[index]

        val x = when (current) {
            is VectorCommand.Line -> current.x
            is VectorCommand.Quad -> current.x
            is VectorCommand.Cubic -> current.x
            else -> return false
        }

        val y = when (current) {
            is VectorCommand.Line -> current.y
            is VectorCommand.Quad -> current.y
            is VectorCommand.Cubic -> current.y
            else -> return false
        }

        val previous = commands
            .subList(0, index)
            .lastOrNull { it !is VectorCommand.Close }
            ?: return false

        val next = commands
            .drop(index + 1)
            .firstOrNull { it !is VectorCommand.Close }

        fun xy(command: VectorCommand): PointF? {
            return endpoint(command)
        }

        val p = xy(previous) ?: return false

        val n = next?.let(::xy)
            ?: PointF(
                x + (x - p.x),
                y + (y - p.y)
            )

        val dx = n.x - p.x
        val dy = n.y - p.y

        val len = kotlin.math.hypot(
            dx.toDouble(),
            dy.toDouble()
        ).toFloat().coerceAtLeast(1f)

        val handle = len / 6f
        val ux = dx / len
        val uy = dy / len

        commands[index] = VectorCommand.Cubic(
            x - ux * handle,
            y - uy * handle,
            x + ux * handle,
            y + uy * handle,
            x,
            y
        )

        return true
    }

    fun convertAnchorToCorner(index: Int): Boolean {
        if (index !in commands.indices) return false

        val command = commands[index]

        commands[index] = when (command) {
            is VectorCommand.Cubic ->
                VectorCommand.Line(command.x, command.y)

            is VectorCommand.Quad ->
                VectorCommand.Line(command.x, command.y)

            else -> return false
        }

        return true
    }
}

class VectorLayer(
    var name: String = "Vector layer",
    var visible: Boolean = true,
    var locked: Boolean = false,
    var opacity: Float = 1f,
    val objects: MutableList<VectorObject> = mutableListOf()
)

/** Independent vector layers and editable path objects. */
class VectorDocument {

    val layers: MutableList<VectorLayer> = mutableListOf()

    var activeLayerIndex: Int = -1

    fun addLayer(name: String = "Vector layer"): VectorLayer {
        return VectorLayer(name).also {
            layers.add(it)
            activeLayerIndex = layers.lastIndex
        }
    }

    fun activeLayer(): VectorLayer? {
        return layers.getOrNull(activeLayerIndex)
    }

    fun addObject(
        commands: List<VectorCommand>,
        style: VectorStyle = VectorStyle(),
        name: String = "Vector path"
    ): VectorObject? {

        val layer = activeLayer() ?: addLayer()

        if (layer.locked) return null

        return VectorObject(
            name = name,
            commands = commands.toMutableList(),
            style = style
        ).also(layer.objects::add)
    }

    fun render(canvas: Canvas) {
        layers.forEach { layer ->

            if (!layer.visible) return@forEach

            val save = canvas.save()

            val layerAlpha = (
                layer.opacity.coerceIn(0f, 1f) * 255
            ).toInt()

            layer.objects.forEach { obj ->

                if (!obj.visible || obj.commands.isEmpty()) {
                    return@forEach
                }

                val path = obj.toPath()
                val style = obj.style

                style.fillColor?.let { color ->

                    val fillPaint = Paint(
                        Paint.ANTI_ALIAS_FLAG
                    ).apply {
                        this.style = Paint.Style.FILL
                        this.color = color
                        alpha = (
                            style.alpha * layerAlpha / 255
                        ).coerceIn(0, 255)
                    }

                    canvas.drawPath(path, fillPaint)
                }

                val strokePaint = Paint(
                    Paint.ANTI_ALIAS_FLAG
                ).apply {
                    this.style = Paint.Style.STROKE
                    color = style.strokeColor
                    strokeWidth = style.strokeWidth.coerceAtLeast(0.1f)
                    strokeCap = style.cap
                    strokeJoin = style.join
                    alpha = (
                        style.alpha * layerAlpha / 255
                    ).coerceIn(0, 255)
                }

                canvas.drawPath(path, strokePaint)
            }

            canvas.restoreToCount(save)
        }
    }

    fun toJson(): JSONObject {
        val rows = JSONArray()

        layers.forEach { layer ->

            val objectsJson = JSONArray()

            layer.objects.forEach { obj ->

                val commandsJson = JSONArray()

                obj.commands.forEach { command ->

                    val row = JSONObject()

                    when (command) {

                        is VectorCommand.Move ->
                            row.put("t", "M")
                                .put("v", JSONArray(listOf(command.x, command.y)))

                        is VectorCommand.Line ->
                            row.put("t", "L")
                                .put("v", JSONArray(listOf(command.x, command.y)))

                        is VectorCommand.Quad ->
                            row.put("t", "Q")
                                .put(
                                    "v",
                                    JSONArray(
                                        listOf(
                                            command.cx,
                                            command.cy,
                                            command.x,
                                            command.y
                                        )
                                    )
                                )

                        is VectorCommand.Cubic ->
                            row.put("t", "C")
                                .put(
                                    "v",
                                    JSONArray(
                                        listOf(
                                            command.c1x,
                                            command.c1y,
                                            command.c2x,
                                            command.c2y,
                                            command.x,
                                            command.y
                                        )
                                    )
                                )

                        VectorCommand.Close ->
                            row.put("t", "Z")
                    }

                    commandsJson.put(row)
                }

                val style = obj.style

                objectsJson.put(
                    JSONObject()
                        .put("id", obj.id)
                        .put("name", obj.name)
                        .put("visible", obj.visible)
                        .put("commands", commandsJson)
                        .put("stroke", style.strokeColor)
                        .put("fill", style.fillColor ?: JSONObject.NULL)
                        .put("width", style.strokeWidth)
                        .put("alpha", style.alpha)
                        .put("cap", style.cap.name)
                        .put("join", style.join.name)
                )
            }

            rows.put(
                JSONObject()
                    .put("name", layer.name)
                    .put("visible", layer.visible)
                    .put("locked", layer.locked)
                    .put("opacity", layer.opacity)
                    .put("objects", objectsJson)
            )
        }

        return JSONObject()
            .put("active", activeLayerIndex)
            .put("layers", rows)
    }

    companion object {

        fun fromJson(json: JSONObject): VectorDocument {

            val document = VectorDocument()
            val rows = json.optJSONArray("layers") ?: JSONArray()

            for (i in 0 until rows.length()) {

                val row = rows.optJSONObject(i) ?: continue

                val layer = VectorLayer(
                    row.optString("name", "Vector layer"),
                    row.optBoolean("visible", true),
                    row.optBoolean("locked", false),
                    row.optDouble("opacity", 1.0).toFloat()
                )

                val objects = row.optJSONArray("objects") ?: JSONArray()

                for (j in 0 until objects.length()) {

                    val obj = objects.optJSONObject(j) ?: continue

                    val commands = mutableListOf<VectorCommand>()
                    val commandRows = obj.optJSONArray("commands") ?: JSONArray()

                    for (k in 0 until commandRows.length()) {

                        val commandRow =
                            commandRows.optJSONObject(k) ?: continue

                        val values =
                            commandRow.optJSONArray("v") ?: JSONArray()

                        fun f(index: Int): Float {
                            return values.optDouble(index).toFloat()
                        }

                        when (commandRow.optString("t")) {

                            "M" -> commands.add(
                                VectorCommand.Move(f(0), f(1))
                            )

                            "L" -> commands.add(
                                VectorCommand.Line(f(0), f(1))
                            )

                            "Q" -> commands.add(
                                VectorCommand.Quad(
                                    f(0), f(1), f(2), f(3)
                                )
                            )

                            "C" -> commands.add(
                                VectorCommand.Cubic(
                                    f(0), f(1), f(2),
                                    f(3), f(4), f(5)
                                )
                            )

                            "Z" -> commands.add(VectorCommand.Close)
                        }
                    }

                    val fill = if (obj.isNull("fill")) {
                        null
                    } else {
                        obj.optInt("fill")
                    }

                    val style = VectorStyle(
                        obj.optInt("stroke", Color.BLACK),
                        fill,
                        obj.optDouble("width", 4.0).toFloat(),
                        obj.optInt("alpha", 255).coerceIn(0, 255),
                        runCatching {
                            Paint.Cap.valueOf(
                                obj.optString("cap", "ROUND")
                            )
                        }.getOrDefault(Paint.Cap.ROUND),
                        runCatching {
                            Paint.Join.valueOf(
                                obj.optString("join", "ROUND")
                            )
                        }.getOrDefault(Paint.Join.ROUND)
                    )

                    layer.objects.add(
                        VectorObject(
                            obj.optString(
                                "id",
                                java.util.UUID.randomUUID().toString()
                            ),
                            obj.optString("name", "Vector path"),
                            commands,
                            style,
                            obj.optBoolean("visible", true)
                        )
                    )
                }

                document.layers.add(layer)
            }

            document.activeLayerIndex = json.optInt(
                "active",
                document.layers.lastIndex
            ).coerceIn(-1, document.layers.lastIndex)

            return document
        }
    }
}