package com.memelab.editor

import com.memelab.editor.ui.Studio

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Compact three-column Selection Area menu inspired by the supplied ibisPaint reference. */
class SelectionAreaPopover(
    context: Context,
    private val state: SelectionState,
    private val actions: Actions,
    private val dp: (Int) -> Int
) : LinearLayout(context) {
    interface Actions {
        fun clearSelection(); fun invertSelection(); fun cutSelection(); fun copySelection()
        fun pasteSelection(); fun removeSelectedArea(); fun adjustSelectionBounds(px: Int)
        fun changeSelectionMode(mode: String)
        fun clearLayer()
        fun selectOpacity()
        fun colorRange(tolerancePct: Int)
    }

    private val panel = 0xE85B5B5B.toInt()
    private val disabled = 0xFF9A9A9A.toInt()
    private val tileViews = mutableListOf<View>()
    private val clipboardViews = mutableListOf<TextView>()

    init {
        orientation = VERTICAL
        setPadding(dp(12), dp(0), dp(12), dp(12))
        elevation = dp(12).toFloat()
        background = GradientDrawable().apply {
            setColor(panel)
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), 0xFF777777.toInt())
        }
        build()
    }

    private fun build() {
        // Small pointer centered over the selected toolbar button.
        addView(object : View(context) {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = panel }
            override fun onDraw(canvas: android.graphics.Canvas) {
                val x = width / 2f
                val path = android.graphics.Path().apply {
                    moveTo(x - dp(12), height.toFloat()); lineTo(x, 0f); lineTo(x + dp(12), height.toFloat()); close()
                }
                canvas.drawPath(path, paint)
            }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(12)))

        val grid = LinearLayout(context).apply { orientation = VERTICAL }
        val first = row(
            item("╲", "Remove\nSelection Area", true) { actions.removeSelectedArea(); refresh() },
            item("▧", "Invert\nSelection Area", true) { actions.invertSelection(); refresh() },
            item("▦", "Clear Layer", false) { actions.clearLayer(); refresh() }
        )
        val second = row(
            item("α", "Select Opacity", false) { actions.selectOpacity(); refresh() },
            item("▧", "Color Range", false) { showColorRangeDialog() },
            item("□", "Expand /\nContract", true) { showExpandContract() }
        )
        grid.addView(first); grid.addView(second)
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val clipboard = row(
            item("✂", "Cut", true, true) { actions.cutSelection(); refresh() },
            item("▢", "Copy", true, true) { actions.copySelection(); refresh() },
            item("▣", "Paste", false, true) { actions.pasteSelection(); refresh() }
        )
        addView(clipboard, LayoutParams(LayoutParams.MATCH_PARENT, dp(88)))
        refresh()
    }

    private fun row(vararg cells: LinearLayout): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        cells.forEach { addView(it, LayoutParams(0, dp(112), 1f)) }
    }

    private fun item(icon: String, title: String, requiresSelection: Boolean, clipboard: Boolean = false, run: () -> Unit): LinearLayout {
        val cell = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), dp(4), dp(2), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener { if (isEnabled) run() }
        }
        val glyph = TextView(context).apply {
            text = icon
            gravity = Gravity.CENTER
            textSize = if (icon == "α") 27f else 29f
            setTextColor(Color.WHITE)
            background = if (clipboard) null else GradientDrawable().apply {
                setColor(Color.TRANSPARENT); setStroke(dp(1), 0xFFE0E0E0.toInt()); cornerRadius = dp(2).toFloat()
            }
            if (!clipboard) { val side = dp(40); layoutParams = LayoutParams(side, side).apply { bottomMargin = dp(8) } }
        }
        val label = TextView(context).apply {
            text = title
            gravity = Gravity.CENTER
            textSize = 11.5f
            setTextColor(Color.WHITE)
            maxLines = 2
        }
        cell.addView(glyph)
        cell.addView(label, LayoutParams(LayoutParams.MATCH_PARENT, dp(34)))
        cell.tag = requiresSelection
        if (clipboard) clipboardViews.add(label) else tileViews.add(cell)
        return cell
    }

    fun refresh() {
        val enabled = state.hasSelection
        tileViews.forEach { v ->
            val requires = v.tag as? Boolean ?: false
            v.isEnabled = !requires || enabled
            v.alpha = if (requires && !enabled) .38f else 1f
        }
        // Cut and Copy require a selection; Paste requires copied pixels.
        clipboardViews.forEachIndexed { index, label ->
            val ok = when (index) { 0, 1 -> enabled; else -> state.hasClipboardContent }
            label.setTextColor(if (ok) Color.WHITE else disabled)
            label.parent?.let { parent -> (parent as? View)?.let { cell -> cell.isEnabled = ok; cell.alpha = if (ok) 1f else .38f } }
        }
    }


    /** Opens the existing canvas color-sampling workflow with an explicit range control. */
    private fun showColorRangeDialog() {
        val dialog = android.app.Dialog(context)
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
            background = GradientDrawable().apply {
                setColor(0xFF424242.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0xFF777777.toInt())
            }
        }
        val title = TextView(context).apply {
            text = "Color Range"
            textSize = 17f
            setTextColor(Color.WHITE)
        }
        val explanation = TextView(context).apply {
            text = "Choose how broadly colors should match. Then tap a color on the canvas to create the selection."
            textSize = 12f
            setTextColor(0xFFD5D5D5.toInt())
            setPadding(0, dp(8), 0, dp(8))
        }
        val value = TextView(context).apply {
            text = "Fuzziness: ${state.colorRangeTolerancePct}%"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        }
        val seek = SeekBar(context).apply {
            max = 100
            progress = state.colorRangeTolerancePct
            Studio.styleSeekBar(this)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    state.colorRangeTolerancePct = progress
                    value.text = "Fuzziness: $progress%"
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        val buttons = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(10), 0, 0)
        }
        val cancel = TextView(context).apply {
            text = "Cancel"
            textSize = 14f
            setTextColor(0xFFD5D5D5.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { dialog.dismiss() }
        }
        val sample = TextView(context).apply {
            text = "Sample on Canvas"
            textSize = 14f
            setTextColor(0xFF8FC7FF.toInt())
            setPadding(dp(12), dp(10), dp(4), dp(10))
            setOnClickListener {
                actions.colorRange(seek.progress)
                dialog.dismiss()
            }
        }
        buttons.addView(cancel)
        buttons.addView(sample)
        content.addView(title)
        content.addView(explanation)
        content.addView(value)
        content.addView(seek)
        content.addView(buttons)
        AppUiNativeTheme.apply(content)
        dialog.setContentView(content)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(dp(300), -2)
    }

    private fun showExpandContract() {
        val dialog = android.app.Dialog(context)
        val content = AppUiNativeTheme.apply(LinearLayout(context).apply {
            orientation = VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(12))
            background = GradientDrawable().apply { setColor(0xFF424242.toInt()); cornerRadius = dp(14).toFloat() }
        }) as LinearLayout
        val title = TextView(context).apply { text = "Expand / Contract"; textSize = 17f; setTextColor(Color.WHITE) }
        val value = TextView(context).apply { text = "${state.expandContractPx} px"; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        val seek = SeekBar(context).apply {
            max = 40; progress = state.expandContractPx + 20
            Studio.styleSeekBar(this)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) value.text = "${progress - 20} px" }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) {
                    val target = (bar?.progress ?: 20) - 20; val delta = target - state.expandContractPx
                    state.expandContractPx = target
                    if (delta != 0) actions.adjustSelectionBounds(delta)
                    refresh()
                }
            })
        }
        content.addView(title); content.addView(value); content.addView(seek)
        val close = TextView(context).apply { text = "Done"; gravity = Gravity.END; setTextColor(0xFF8FC7FF.toInt()); setPadding(0, dp(12), dp(4), 0); setOnClickListener { dialog.dismiss() } }
        content.addView(close)
        AppUiNativeTheme.apply(content)
        dialog.setContentView(content)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(dp(280), -2)
    }
}
