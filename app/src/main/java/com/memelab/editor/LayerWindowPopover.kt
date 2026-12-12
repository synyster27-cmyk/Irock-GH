package com.memelab.editor

import com.memelab.editor.ui.Studio

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

/** Snapshot model used by the compact layer window. */
data class LayerWindowItem(
    val id: String,
    val name: String,
    val visible: Boolean,
    val opacity: Float,
    val blendMode: LayerBlendMode,
    val alphaLocked: Boolean,
    val thumbnailUrl: String? = null
)

class LayerWindowPopover(
    private val activity: Activity,
    private val canvas: MemeCanvasView,
    private val anchor: View,
    private val onClosed: () -> Unit
) {
    private val density = activity.resources.displayMetrics.density
    private var popup: PopupWindow? = null
    private fun d(v: Int) = (v * density).toInt()
    private fun label(text: String, size: Float = 13f, color: Int = Color.WHITE) = TextView(activity).apply {
        this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
    }
    private fun button(text: String, action: () -> Unit, w: Int = 42) = TextView(activity).apply {
        this.text = text; textSize = 17f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(Color.rgb(65,65,68)); cornerRadius = d(7).toFloat(); setStroke(d(1), Color.argb(55,255,255,255)) }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(d(w), d(38)).apply { setMargins(d(2), d(2), d(2), d(2)) }
    }
    private fun snapshot(): List<LayerWindowItem> = canvas.layers.indices.reversed().map { i ->
        val l = canvas.layers[i]
        LayerWindowItem("${l.stableId}", l.name, l.visible, l.opacity, l.blendMode, l.alphaLocked)
    }

    fun show() {
        if (popup?.isShowing == true) return
        val root = AppUiNativeTheme.apply(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(10),d(9),d(10),d(9))
            background = GradientDrawable().apply { setColor(Color.argb(224,48,48,48)); cornerRadius = d(12).toFloat(); setStroke(d(1),Color.argb(70,255,255,255)) }
        }) as LinearLayout
        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Layer",18f), LinearLayout.LayoutParams(0,d(36),1f))
        header.addView(button("＋", { canvas.addPaintLayerAbove(canvas.activeLayerIndex); refresh() }, 40))
        header.addView(button("▣", { canvas.duplicateLayer(canvas.activeLayerIndex); refresh() }, 40))
        header.addView(button("⇩", { if (!canvas.mergeActiveLayerDown()) toast(canvas.lastLayerOperationError.ifBlank { "Cannot merge this layer down" }) else refresh() }, 40))
        header.addView(button("⌧", { if (!canvas.clearActiveLayer()) toast("Layer is locked or alpha-locked") else refresh() }, 40))
        header.addView(button("⌫", { if (canvas.layers.size > 1 && canvas.deleteLayer(canvas.activeLayerIndex)) refresh() else toast("At least one layer must remain") }, 40))
        root.addView(header)

        val active = canvas.layers.getOrNull(canvas.activeLayerIndex)
        root.addView(label("Opacity  ${((active?.opacity ?: 1f)*100).toInt()}%",12f,Color.LTGRAY))
        val opacity = SeekBar(activity).apply {
            max = 100; progress = ((active?.opacity ?: 1f)*100).toInt()
            Studio.styleSeekBar(this)
            setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) { canvas.setLayerOpacity(canvas.activeLayerIndex,value/100f); (root.getChildAt(1) as? TextView)?.text = "Opacity  ${value}%" }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) { canvas.beginHistoryTransaction("Layer Opacity") }
                override fun onStopTrackingTouch(seekBar: SeekBar?) { canvas.endHistoryTransaction(); refresh() }
            })
        }
        root.addView(opacity, LinearLayout.LayoutParams(-1,d(32)))

        val controls = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        controls.addView(label("Blend",12f,Color.LTGRAY), LinearLayout.LayoutParams(d(48),d(38)))
        val availableModes = LayerBlendMode.availableModes()
        val spinner = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item,
                availableModes.map { it.name.replace('_', ' ').lowercase().replaceFirstChar { c -> c.uppercase() } })
            setSelection(availableModes.indexOf(active?.blendMode).coerceAtLeast(0))
            onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    availableModes.getOrNull(position)?.let { canvas.setLayerBlendMode(canvas.activeLayerIndex,it) }
                }
            }
        }
        controls.addView(spinner, LinearLayout.LayoutParams(0,d(38),1f))
        controls.addView(button(if(active?.alphaLocked == true) "α✓" else "α", { canvas.toggleAlphaLock(canvas.activeLayerIndex); refresh() }, 48))
        root.addView(controls)
        root.addView(label("Layers",12f,Color.LTGRAY))

        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { isFillViewport = false; addView(list) }
        snapshot().forEach { item ->
            val index = canvas.layers.indexOfFirst { it.stableId == item.id }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(5),d(3),d(5),d(3))
                background = GradientDrawable().apply { setColor(if(index == canvas.activeLayerIndex) Color.rgb(82,91,105) else Color.argb(80,0,0,0)); cornerRadius = d(7).toFloat() }
            }
            val thumb = ImageView(activity).apply {
                background = TransparencyCheckerDrawable(density)
                scaleType = ImageView.ScaleType.FIT_CENTER
                canvas.layerThumbnail(index,72)?.let { setImageBitmap(it) }
            }
            row.addView(thumb, LinearLayout.LayoutParams(d(48),d(42)))
            row.addView(label(item.name,13f), LinearLayout.LayoutParams(0,d(42),1f).apply { leftMargin=d(8) })
            row.addView(button(if(item.visible) "◉" else "○", { canvas.setLayerVisibility(index,!item.visible); refresh() }, 38))
            row.addView(button("↑", { canvas.moveLayer(index,1); refresh() }, 34))
            row.addView(button("↓", { canvas.moveLayer(index,-1); refresh() }, 34))
            row.setOnClickListener { canvas.selectLayer(index); refresh() }
            list.addView(row, LinearLayout.LayoutParams(-1,d(50)).apply { bottomMargin=d(3) })
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1,d(220)))
        AppUiNativeTheme.apply(root)

        popup = PopupWindow(root, d(370), d(430), true).apply {
            isOutsideTouchable = true; setBackgroundDrawable(GradientDrawable().apply { setColor(Color.TRANSPARENT) })
            setOnDismissListener { onClosed() }
        }
        root.measure(View.MeasureSpec.makeMeasureSpec(d(370),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(d(430),View.MeasureSpec.AT_MOST))
        val loc = IntArray(2); anchor.getLocationOnScreen(loc)
        val x = (loc[0] + anchor.width - d(370)).coerceAtLeast(d(4))
        val y = (loc[1] - d(438)).coerceAtLeast(d(4))
        popup?.showAtLocation(anchor,Gravity.TOP or Gravity.LEFT,x,y)
    }
    private fun refresh() { dismiss(); show() }
    private fun toast(message: String) = Toast.makeText(activity,message,Toast.LENGTH_SHORT).show()
    fun dismiss() { popup?.setOnDismissListener(null); popup?.dismiss(); popup = null }
    val isShowing: Boolean get() = popup?.isShowing == true
}

/** Checkerboard used behind layer previews so transparent pixels are visibly distinct from white artwork. */
class TransparencyCheckerDrawable(private val density: Float) : android.graphics.drawable.Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: android.graphics.Canvas) {
        val b = bounds
        val cell = (8f * density).coerceAtLeast(4f)
        val light = 0xFFF2F2F2.toInt()
        val dark = 0xFFD5D5D5.toInt()
        var y = b.top.toFloat(); var row = 0
        while (y < b.bottom) {
            var x = b.left.toFloat(); var col = 0
            while (x < b.right) {
                paint.color = if ((row + col) % 2 == 0) light else dark
                canvas.drawRect(x, y, minOf(x + cell, b.right.toFloat()), minOf(y + cell, b.bottom.toFloat()), paint)
                x += cell; col++
            }
            y += cell; row++
        }
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}
