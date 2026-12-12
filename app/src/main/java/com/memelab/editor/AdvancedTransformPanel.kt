package com.memelab.editor

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Custom dark Advanced Transform panel. Keeps the existing transform state and callbacks unchanged. */
object AdvancedTransformPanel {
    fun show(context: Context, bounds: RectF, onPreview: (AdvancedTransformControls) -> Unit, onApply: () -> Unit, onCancel: () -> Unit) {
        val state = AdvancedTransformControls(bounds)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val bg = Color.rgb(27, 29, 34)
        val card = Color.rgb(39, 42, 49)
        val accent = Color.rgb(91, 174, 255)
        val muted = Color.rgb(164, 171, 183)
        fun rounded(color: Int, radius: Int = 12, stroke: Int? = null) = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
            background = rounded(bg, 18)
        }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titleStack = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleStack.addView(TextView(context).apply {
            text = "Advanced Transform"; setTextColor(Color.WHITE); textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
        })
        titleStack.addView(TextView(context).apply {
            text = "Precise layer positioning and geometry"; setTextColor(muted); textSize = 11f
        })
        header.addView(titleStack, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(context).apply {
            text = "✕"; textSize = 18f; gravity = Gravity.CENTER; setTextColor(muted)
            background = rounded(card, 10); setOnClickListener { dialog.dismiss(); onCancel() }
        }
        header.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        root.addView(header)
        val note = TextView(context).apply {
            text = "Changes preview live on the canvas. Apply commits them; Cancel restores the original transform."
            setTextColor(muted); textSize = 11f; setPadding(dp(2), dp(8), dp(2), dp(12))
        }
        root.addView(note)

        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(context).apply {
            isFillViewport = false
            addView(body, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val numericFields = mutableListOf<EditText>()
        var currentSection: LinearLayout = body
        fun values() = listOf(state.offsetX, state.offsetY, state.width, state.height, state.rotationDeg, state.skewXDeg, state.skewYDeg, state.pivotX, state.pivotY)
        fun section(name: String, subtitle: String) {
            val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); background = rounded(card, 13); }
            val heading = TextView(context).apply { text = name.uppercase(Locale.US); setTextColor(accent); textSize = 11f; setTypeface(typeface, Typeface.BOLD); letterSpacing = .08f }
            wrap.addView(heading)
            wrap.addView(TextView(context).apply { text = subtitle; setTextColor(muted); textSize = 10f; setPadding(0, dp(2), 0, dp(7)) })
            body.addView(wrap, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(9) })
            currentSection = wrap
        }
        fun fieldRow(title: String, initial: Float, changed: (Float) -> Unit): EditText {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
            row.addView(TextView(context).apply { text = title; setTextColor(Color.rgb(232,235,241)); textSize = 13f }, LinearLayout.LayoutParams(0, dp(42), 1f))
            val edit = EditText(context).apply {
                setSingleLine(true)
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(String.format(Locale.US, "%.1f", if (initial.isFinite()) initial else 0f))
                setTextColor(Color.WHITE); setHintTextColor(muted); textSize = 13f
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(8), 0)
                background = rounded(Color.rgb(51, 55, 64), 9, Color.rgb(69, 75, 87))
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { s?.toString()?.toFloatOrNull()?.let(changed) }
                    override fun afterTextChanged(e: Editable?) {}
                })
            }
            row.addView(edit, LinearLayout.LayoutParams(dp(112), dp(40)))
            currentSection.addView(row)
            numericFields.add(edit)
            return edit
        }

        section("Position", "Canvas pixel offsets")
        fieldRow("X offset", 0f) { state.setPosition(it, state.offsetY); onPreview(state) }
        fieldRow("Y offset", 0f) { state.setPosition(state.offsetX, it); onPreview(state) }

        section("Size", "Canvas dimensions")
        val aspect = CheckBox(context).apply {
            text = "Lock aspect ratio"; textSize = 12f; setTextColor(Color.WHITE)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            setOnCheckedChangeListener { _, checked -> state.keepAspect = checked }
        }
        currentSection.addView(aspect)
        fieldRow("Width", state.width) { state.setWidth(it); onPreview(state) }
        fieldRow("Height", state.height) { state.setHeight(it); onPreview(state) }

        section("Rotation & Skew", "Angles in degrees")
        fieldRow("Rotation", 0f) { state.setRotation(it); onPreview(state) }
        fieldRow("Skew X", 0f) { state.setSkew(it, state.skewYDeg); onPreview(state) }
        fieldRow("Skew Y", 0f) { state.setSkew(state.skewXDeg, it); onPreview(state) }

        section("Pivot", "Canvas coordinate origin for transforms")
        fieldRow("Pivot X", state.pivotX) { state.setPivot(it, state.pivotY); onPreview(state) }
        fieldRow("Pivot Y", state.pivotY) { state.setPivot(state.pivotX, it); onPreview(state) }

        section("Flip", "Mirror the selected layer")
        val flipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val flipX = CheckBox(context).apply { text = "Horizontal"; textSize = 12f; setTextColor(Color.WHITE); buttonTintList = android.content.res.ColorStateList.valueOf(accent); setOnCheckedChangeListener { _, checked -> if (checked != state.flipX) state.toggleFlipX(); onPreview(state) } }
        val flipY = CheckBox(context).apply { text = "Vertical"; textSize = 12f; setTextColor(Color.WHITE); buttonTintList = android.content.res.ColorStateList.valueOf(accent); setOnCheckedChangeListener { _, checked -> if (checked != state.flipY) state.toggleFlipY(); onPreview(state) } }
        flipRow.addView(flipX, LinearLayout.LayoutParams(0, dp(42), 1f)); flipRow.addView(flipY, LinearLayout.LayoutParams(0, dp(42), 1f)); currentSection.addView(flipRow)

        val reset = TextView(context).apply {
            text = "↺   Reset values"; gravity = Gravity.CENTER; textSize = 13f; setTextColor(accent)
            background = rounded(Color.rgb(37, 47, 61), 11, Color.rgb(59, 91, 126))
            setOnClickListener {
                state.reset(); aspect.isChecked = false; flipX.isChecked = false; flipY.isChecked = false
                val vals = values()
                numericFields.forEachIndexed { index, edit -> edit.setText(String.format(Locale.US, "%.1f", vals[index])) }
                onPreview(state)
            }
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(reset, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)).apply { topMargin = dp(3) })

        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }
        fun action(text: String, fill: Int, textColor: Int, callback: () -> Unit, weight: Float) = TextView(context).apply {
            this.text = text; gravity = Gravity.CENTER; textSize = 13f; setTypeface(typeface, Typeface.BOLD); setTextColor(textColor); background = rounded(fill, 11)
            setOnClickListener { callback() }
            actions.addView(this, LinearLayout.LayoutParams(0, dp(46), weight).apply { if (actions.childCount > 0) marginStart = dp(8) })
        }
        action("Cancel", Color.rgb(54, 58, 67), Color.WHITE, { dialog.dismiss(); onCancel() }, 1f)
        action("Apply", accent, Color.rgb(15, 25, 37), { dialog.dismiss(); onApply() }, 1.25f)
        root.addView(actions)

        dialog.setContentView(root)
        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setLayout((context.resources.displayMetrics.widthPixels * .94f).toInt(), (context.resources.displayMetrics.heightPixels * .88f).toInt())
            window.setGravity(Gravity.CENTER)
        }
        dialog.setOnCancelListener { onCancel() }
        dialog.show()
        dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * .94f).toInt(), (context.resources.displayMetrics.heightPixels * .88f).toInt())
    }
}
