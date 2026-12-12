package com.memelab.editor

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import com.memelab.editor.ui.Studio
import kotlin.math.roundToInt

/** Compact ibisPaint-inspired color window. */
class ColorWindowPopover(
    context: Context,
    initialColor: Int,
    previousColor: Int,
    paletteColors: MutableList<Int>,
    private val dp: (Int) -> Int,
    private val onColorChanged: (Int) -> Unit,
    private val onSaveColor: (Int) -> Unit,
    private val onPickFromCanvas: () -> Unit
) : LinearLayout(context) {
    private enum class Mode { PALETTE, RGB, HSB }
    private var mode = Mode.RGB
    private var current = initialColor
    private var oldColor = previousColor
    private val palette = paletteColors
    private val oldPreview = View(context)
    private val newPreview = View(context)
    private val hexLabel = TextView(context)
    private val controls = LinearLayout(context)
    private val paletteArea = LinearLayout(context)
    private val wheel: ColorWheelView
    private val opacityBar: SeekBar
    private val modeButtons = mutableMapOf<Mode, TextView>()

    init {
        orientation = VERTICAL
        setPadding(dp(8), dp(7), dp(8), dp(7))
        // Keep this popup independent from the app's general settings theme:
        // ibisPaint's color window is a dark, neutral floating tool panel.
        background = GradientDrawable().apply {
            setColor(0xF05A5A5A.toInt())
            cornerRadius = dp(15).toFloat()
            setStroke(dp(1), 0x887A7A7A.toInt())
        }
        elevation = dp(14).toFloat()

        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(context).apply {
            text = "Color"; textSize = 17f; setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LayoutParams(0, dp(34), 1f))
        val previewPair = LinearLayout(context).apply {
            orientation = HORIZONTAL
            background = rounded(0xFF080808.toInt(), 10)
            clipToOutline = true
        }
        previewPair.addView(oldPreview, LayoutParams(dp(34), dp(26)))
        previewPair.addView(newPreview, LayoutParams(dp(34), dp(26)))
        header.addView(previewPair)
        addView(header)

        wheel = ColorWheelView(context, current) { color -> setColor(color, true) }
        // Keep the wheel dominant without letting the color window become oversized
        // on narrow phones. Its square drawing area follows the popup's available width.
        val screenWidthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        // Let the wheel occupy almost the full inner width, as in ibisPaint X.
        // The former 270dp cap made the wheel visibly too small on modern phones.
        val wheelHeightDp = minOf(318f, (screenWidthDp * 0.88f - 18f).coerceAtLeast(250f))
        addView(wheel, LayoutParams(-1, dp(wheelHeightDp.roundToInt())))

        hexLabel.apply { textSize = 13f; setTextColor(Color.WHITE); setPadding(dp(12), dp(2), 0, dp(4)) }
        addView(hexLabel)

        controls.orientation = VERTICAL
        addView(controls, LayoutParams(-1, -2))

        val opacityRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(5), dp(4), dp(5)) }
        val opacityValue = TextView(context).apply { setTextColor(Color.WHITE); textSize = 12f; gravity = Gravity.CENTER; text = "${Color.alpha(current) * 100 / 255}%" }
        opacityBar = SeekBar(context).apply { max = 255; progress = Color.alpha(current); Studio.styleSeekBar(this) }
        opacityRow.addView(opacityValue, LayoutParams(dp(42), dp(34)))
        opacityRow.addView(roundButton("−") { opacityBar.progress = (opacityBar.progress - 1).coerceAtLeast(0) }, LayoutParams(dp(32), dp(34)))
        opacityRow.addView(opacityBar, LayoutParams(0, dp(32), 1f))
        opacityRow.addView(roundButton("+") { opacityBar.progress = (opacityBar.progress + 1).coerceAtMost(255) }, LayoutParams(dp(32), dp(34)))
        addView(opacityRow)
        opacityBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                opacityValue.text = "${progress * 100 / 255}%"
                if (fromUser) setColor((current and 0x00FFFFFF) or (progress shl 24), false)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })

        paletteArea.orientation = VERTICAL
        paletteArea.setPadding(dp(8), dp(6), dp(8), dp(4))
        addView(paletteArea)

        val tabs = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER
            background = rounded(Color.BLACK, 9)
        }
        listOf(Mode.PALETTE to "▦\nPalette", Mode.RGB to "◉\nRGB", Mode.HSB to "◉\nHSB").forEach { (tabMode, label) ->
            val button = TextView(context).apply {
                text = label; gravity = Gravity.CENTER; textSize = 11f; setTextColor(Color.WHITE)
                setPadding(0, dp(5), 0, dp(5)); setOnClickListener { selectMode(tabMode) }
            }
            modeButtons[tabMode] = button
            tabs.addView(button, LayoutParams(0, dp(46), 1f))
        }
        addView(tabs, LayoutParams(-1, dp(46)))

        updatePreview()
        selectMode(Mode.RGB)
    }

    private fun selectMode(newMode: Mode) {
        mode = newMode
        modeButtons.forEach { (key, button) ->
            button.setTextColor(if (key == mode) 0xFF75B8FF.toInt() else Color.WHITE)
        }
        controls.removeAllViews()
        paletteArea.removeAllViews()
        when (mode) {
            Mode.RGB -> addColorSliders(listOf("R" to Color.red(current), "G" to Color.green(current), "B" to Color.blue(current)), 255)
            Mode.HSB -> {
                val hsv = FloatArray(3); Color.colorToHSV(current, hsv)
                addColorSliders(listOf("H" to hsv[0].roundToInt(), "S" to (hsv[1] * 100).roundToInt(), "B" to (hsv[2] * 100).roundToInt()), 100, hueMax = 360)
            }
            Mode.PALETTE -> {
                val all = (palette.distinct() + listOf(current)).distinct()
                all.chunked(7).forEach { colors ->
                    val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
                    colors.forEach { color ->
                        row.addView(View(context).apply {
                            background = rounded(color, 5).also { it.setStroke(dp(1), 0x99FFFFFF.toInt()) }
                            setOnClickListener { setColor(color, true) }
                            setOnLongClickListener { onSaveColor(color); true }
                        }, LayoutParams(dp(31), dp(31)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                    }
                    paletteArea.addView(row)
                }
                val actions = LinearLayout(context).apply { orientation = HORIZONTAL }
                actions.addView(smallAction("＋ Save") { onSaveColor(current); if (current !in palette) palette.add(current); selectMode(Mode.PALETTE) }, LayoutParams(0, dp(34), 1f))
                actions.addView(smallAction("Pick canvas") { onPickFromCanvas() }, LayoutParams(0, dp(34), 1f))
                paletteArea.addView(actions)
            }
        }
    }

    private fun addColorSliders(values: List<Pair<String, Int>>, maxValue: Int, hueMax: Int = maxValue) {
        values.forEachIndexed { index, item ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(3), dp(1), dp(3), dp(1)) }
            val label = TextView(context).apply { text = item.second.toString(); textSize = 12f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
            val bar = SeekBar(context).apply {
                max = if (mode == Mode.HSB && index == 0) hueMax else maxValue
                progress = item.second.coerceIn(0, max)
                Studio.styleSeekBar(this)
                val channelColor = when (index) { 0 -> 0xFFFF3030.toInt(); 1 -> 0xFF20E65A.toInt(); else -> 0xFF2455FF.toInt() }
                progressTintList = android.content.res.ColorStateList.valueOf(channelColor)
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            }
            row.addView(label, LayoutParams(dp(34), dp(32)))
            row.addView(roundButton("−") { bar.progress = (bar.progress - 1).coerceAtLeast(0) }, LayoutParams(dp(30), dp(32)))
            row.addView(bar, LayoutParams(0, dp(30), 1f))
            row.addView(roundButton("+") { bar.progress = (bar.progress + 1).coerceAtMost(bar.max) }, LayoutParams(dp(30), dp(32)))
            controls.addView(row)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    label.text = progress.toString()
                    if (!fromUser) return
                    val next = if (mode == Mode.RGB) {
                        val r = if (index == 0) progress else Color.red(current)
                        val g = if (index == 1) progress else Color.green(current)
                        val b = if (index == 2) progress else Color.blue(current)
                        Color.argb(Color.alpha(current), r, g, b)
                    } else {
                        val hsv = FloatArray(3); Color.colorToHSV(current, hsv)
                        hsv[index] = if (index == 0) progress.toFloat() else progress / 100f
                        Color.HSVToColor(Color.alpha(current), hsv)
                    }
                    setColor(next, false)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        }
    }

    private fun setColor(color: Int, refreshControls: Boolean) {
        if (color != current) oldColor = current
        current = color
        if (wheel.selectedColor != color) wheel.setColor(color)
        onColorChanged(color)
        updatePreview()
        if (refreshControls) selectMode(mode)
    }

    private fun updatePreview() {
        oldPreview.background = rounded(oldColor, 0)
        newPreview.background = rounded(current, 0)
        hexLabel.text = AdvancedColorStudio.hex(current)
    }

    fun setCurrentColor(color: Int) { if (color != current) setColor(color, true) }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun roundButton(symbol: String, action: () -> Unit) = TextView(context).apply {
        text = symbol; gravity = Gravity.CENTER; textSize = 20f; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
        setOnClickListener { action() }
    }

    private fun smallAction(textValue: String, action: () -> Unit) = TextView(context).apply {
        text = textValue; gravity = Gravity.CENTER; textSize = 11f; setTextColor(Color.WHITE)
        setOnClickListener { action() }
    }
}
