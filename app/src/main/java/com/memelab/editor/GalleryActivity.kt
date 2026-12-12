package com.memelab.editor

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Window
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.util.LruCache
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.Executors

/**
 * "My Gallery": the first screen of the app, modeled on ibis Paint X.
 *
 *  - tap a thumbnail to select it, then press Edit to continue the project
 *  - "+" starts a separate new canvas
 *  - long-press a thumbnail for Edit / Rename / Duplicate / Delete
 *  - "Select" lets you tick several artworks to duplicate or delete them together
 */
class GalleryActivity : Activity() {
    private lateinit var store: GalleryStore
    private lateinit var titleView: TextView
    private lateinit var selectButton: TextView
    private lateinit var gridHost: LinearLayout
    private lateinit var emptyView: TextView
    private lateinit var bottomBar: LinearLayout

    private var selectMode = false
    private val selected = linkedSetOf<String>()
    private var entries: List<GalleryStore.Entry> = emptyList()

    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val thumbs = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 16L).toInt().coerceAtLeast(2 * 1024 * 1024)) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private val barColor = Color.rgb(52, 52, 52)
    private val paperColor = Color.rgb(243, 243, 233)
    private val blue = Color.rgb(74, 144, 226)
    private val ink = Color.rgb(25, 25, 25)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppUiThemePalette.selected = getSharedPreferences("ava_ui_v1", MODE_PRIVATE)
            .getInt("app_ui_theme", AppUiTheme.CLASSIC_IBIS)
            .coerceIn(AppUiTheme.CLASSIC_IBIS, AppUiTheme.OBSIDIAN_STUDIO)
        store = GalleryStore.shared(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = barColor
        window.navigationBarColor = barColor

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(barColor) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        // Header: centered title, "Select" on the right.
        val header = FrameLayout(this).apply { setBackgroundColor(barColor) }
        titleView = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        }
        header.addView(titleView, FrameLayout.LayoutParams(-1, -1))
        selectButton = TextView(this).apply {
            text = "Select"; setTextColor(blue); textSize = 17f; gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { setSelectMode(!selectMode) }
        }
        header.addView(selectButton, FrameLayout.LayoutParams(-2, -1, Gravity.END))
        root.addView(header, LinearLayout.LayoutParams(-1, dp(48)))

        // Body: grid of artworks, or a hint when there are none.
        val body = FrameLayout(this).apply { setBackgroundColor(paperColor) }
        gridHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(16)) }
        body.addView(ScrollView(this).apply { isFillViewport = true; addView(gridHost, ViewGroup.LayoutParams(-1, -2)) }, FrameLayout.LayoutParams(-1, -1))
        emptyView = TextView(this).apply {
            text = "No artwork yet.\nTap ＋ to start a new canvas."
            setTextColor(Color.rgb(110, 110, 105)); textSize = 16f; gravity = Gravity.CENTER; visibility = View.GONE
        }
        body.addView(emptyView, FrameLayout.LayoutParams(-1, -1))
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))

        bottomBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(barColor) }
        root.addView(bottomBar, LinearLayout.LayoutParams(-1, dp(56)))

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (selectMode) setSelectMode(false) else super.onBackPressed()
    }

    // ── state ────────────────────────────────────────────────────────────────────

    private fun setSelectMode(on: Boolean) {
        selectMode = on
        selected.clear()
        refresh()
    }

    private fun refresh() {
        entries = store.list()
        selected.retainAll(entries.map { it.id }.toSet())
        titleView.text = if (selectMode) "${selected.size} selected" else "My Gallery (${entries.size})"
        selectButton.text = if (selectMode) "Done" else "Select"
        selectButton.visibility = if (entries.isEmpty()) View.INVISIBLE else View.VISIBLE
        if (entries.isEmpty() && selectMode) { selectMode = false; selectButton.text = "Select" }
        emptyView.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        rebuildGrid()
        rebuildBottomBar()
    }

    // ── grid ─────────────────────────────────────────────────────────────────────

    private fun rebuildGrid() {
        gridHost.removeAllViews()
        val cellW = resources.displayMetrics.widthPixels / 2
        val boxW = cellW - dp(36)
        val boxH = (boxW * 1.3f).toInt()
        entries.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { e -> row.addView(buildTile(e, boxW, boxH), LinearLayout.LayoutParams(0, -2, 1f)) }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            gridHost.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun buildTile(e: GalleryStore.Entry, boxW: Int, boxH: Int): View {
        val aspect = e.width.toFloat() / e.height.coerceAtLeast(1)
        var iw = boxW
        var ih = (iw / aspect).toInt()
        if (ih > boxH) { ih = boxH; iw = (ih * aspect).toInt() }
        val isSelected = e.id in selected

        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, dp(6))
        }
        val holder = FrameLayout(this)
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(if (isSelected) dp(3) else dp(1), if (isSelected) blue else Color.rgb(150, 150, 150))
            }
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        holder.addView(image, FrameLayout.LayoutParams(iw, ih))
        if (selectMode) {
            val badge = TextView(this).apply {
                text = if (isSelected) "✓" else ""; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (isSelected) blue else Color.argb(150, 0, 0, 0))
                    setStroke(dp(2), Color.WHITE)
                }
            }
            holder.addView(badge, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
        }
        tile.addView(holder, LinearLayout.LayoutParams(iw, ih))
        tile.addView(TextView(this).apply {
            text = e.name; setTextColor(ink); textSize = 16f; gravity = Gravity.CENTER
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(6), dp(2), dp(6), 0)
        }, LinearLayout.LayoutParams(boxW, -2))

        loadThumbnail(e, image)
        tile.setOnClickListener {
            if (selectMode) toggle(e.id) else {
                selected.clear()
                selected.add(e.id)
                refresh()
            }
        }
        tile.setOnLongClickListener { if (selectMode) toggle(e.id) else showActions(e); true }
        return tile
    }

    private fun loadThumbnail(e: GalleryStore.Entry, target: ImageView) {
        val key = "${e.id}:${e.modified}"
        target.tag = key
        thumbs.get(key)?.let { target.setImageBitmap(it); return }
        val file = store.thumbFile(e.id)
        if (!file.exists()) return
        try {
            worker.execute {
                val bmp = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() ?: return@execute
                ui.post {
                    thumbs.put(key, bmp)
                    if (target.tag == key) target.setImageBitmap(bmp)
                }
            }
        } catch (_: Exception) { /* activity is closing */ }
    }

    private fun toggle(id: String) {
        if (!selected.remove(id)) selected.add(id)
        refresh()
    }

    // ── bottom bar ───────────────────────────────────────────────────────────────

    private fun rebuildBottomBar() {
        bottomBar.removeAllViews()
        if (!selectMode) {
            bottomBar.addView(barButton("＋", 30f) { showNewDialog() }, LinearLayout.LayoutParams(dp(76), -1))
            val chosen = selected.singleOrNull()?.let { id -> entries.firstOrNull { it.id == id } }
            bottomBar.addView(barButton("Edit", 17f, enabled = chosen != null) {
                chosen?.let { edit(it) }
            }, LinearLayout.LayoutParams(0, -1, 1f))
            return
        }
        val oneSelected = selected.singleOrNull()?.let { id -> entries.firstOrNull { it.id == id } }
        val some = selected.isNotEmpty()
        bottomBar.addView(barButton("Edit", 16f, enabled = oneSelected != null) { oneSelected?.let { edit(it) } }, LinearLayout.LayoutParams(0, -1, 1f))
        bottomBar.addView(barButton("Duplicate", 16f, enabled = some) { duplicate(selected.toList()) }, LinearLayout.LayoutParams(0, -1, 1f))
        bottomBar.addView(barButton("Delete", 16f, enabled = some, color = Color.rgb(235, 90, 80)) { confirmDelete(selected.toList()) }, LinearLayout.LayoutParams(0, -1, 1f))
    }

    private fun barButton(label: String, size: Float, enabled: Boolean = true, color: Int = blue, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = size; gravity = Gravity.CENTER; setTextColor(color); alpha = if (enabled) 1f else 0.35f
        isEnabled = enabled
        setOnClickListener { onClick() }
    }

    // ── actions ──────────────────────────────────────────────────────────────────

    private fun edit(e: GalleryStore.Entry) {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(GalleryStore.EXTRA_ID, e.id)
            .putExtra(GalleryStore.EXTRA_MODE, GalleryStore.MODE_EDIT))
    }

    /** Custom artwork action sheet; avoids the stock Android list-dialog appearance. */
    private fun showActions(e: GalleryStore.Entry) {
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val surface = Color.rgb(29, 31, 36)
        val raised = Color.rgb(42, 45, 52)
        val primary = Color.rgb(246, 247, 250)
        val secondary = Color.rgb(160, 166, 176)
        val accent = Color.rgb(105, 164, 255)
        val danger = Color.rgb(244, 105, 100)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(surface)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(63, 67, 76))
            }
            setPadding(dp(16), dp(10), dp(16), dp(14))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(5), 0, dp(13))
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = e.name
                setTextColor(primary)
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            addView(TextView(context).apply {
                text = "ARTWORK OPTIONS"
                setTextColor(secondary)
                textSize = 10f
                letterSpacing = 0.12f
                setPadding(0, dp(3), 0, 0)
            })
        }
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "×"
            textSize = 26f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            background = roundedFill(raised, dp(30))
            contentDescription = "Close"
            setOnClickListener { dlg.dismiss() }
        }, LinearLayout.LayoutParams(dp(38), dp(38)))
        card.addView(header, LinearLayout.LayoutParams(-1, -2))

        fun addAction(icon: Int, label: String, detail: String, tint: Int, onClick: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(Color.rgb(57, 61, 70)))
                    addState(intArrayOf(), ColorDrawable(raised))
                }
                setPadding(dp(11), dp(8), dp(12), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener { dlg.dismiss(); onClick() }
            }
            row.addView(ActionGlyphView(this, icon, tint), LinearLayout.LayoutParams(dp(38), dp(38)))
            val labels = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                addView(TextView(context).apply {
                    text = label; setTextColor(tint); textSize = 15f; setTypeface(null, Typeface.BOLD)
                })
                addView(TextView(context).apply {
                    text = detail; setTextColor(secondary); textSize = 11f; setPadding(0, dp(2), 0, 0)
                })
            }
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply { text = "›"; textSize = 25f; setTextColor(secondary); gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(22), -1))
            card.addView(row, LinearLayout.LayoutParams(-1, dp(58)))
        }

        addAction(ActionGlyphView.EDIT, "Edit", "Continue working on this artwork", accent) { edit(e) }
        addAction(ActionGlyphView.RENAME, "Rename", "Change the artwork name", primary) { showRename(e) }
        addAction(ActionGlyphView.DUPLICATE, "Duplicate", "Create a separate copy", primary) { duplicate(listOf(e.id)) }
        addAction(ActionGlyphView.DELETE, "Delete", "Remove this artwork permanently", danger) { confirmDelete(listOf(e.id)) }

        val frame = FrameLayout(this).apply {
            setPadding(dp(12), 0, dp(12), dp(18))
            addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }
        dlg.setContentView(frame)
        dlg.setCanceledOnTouchOutside(true)
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.48f }
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
        }
        dlg.show()
        dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun roundedFill(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun showRename(e: GalleryStore.Entry) {
        val input = EditText(this).apply {
            setText(e.name); setSelectAllOnFocus(true); setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(InputFilter.LengthFilter(GalleryStore.MAX_NAME))
        }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(input, FrameLayout.LayoutParams(-1, -2)) }
        val dlg = dialog().setTitle("Rename").setView(box)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Rename") { _, _ ->
                if (input.text.isNullOrBlank()) Toast.makeText(this, "Name can't be empty", Toast.LENGTH_SHORT).show()
                else { store.rename(e.id, input.text.toString()); refresh() }
            }.create()
        dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
    }

    private fun duplicate(ids: List<String>) {
        var made = 0
        ids.forEach { if (store.duplicate(it) != null) made++ }
        if (made < ids.size) Toast.makeText(this, "Couldn't duplicate every artwork (not enough storage?)", Toast.LENGTH_LONG).show()
        if (selectMode) { selectMode = false; selected.clear() }
        refresh()
    }

    private fun confirmDelete(ids: List<String>) {
        if (ids.isEmpty()) return
        val what = if (ids.size == 1) "\"${entries.firstOrNull { it.id == ids[0] }?.name ?: "this artwork"}\"" else "${ids.size} artworks"
        dialog().setTitle("Delete").setMessage("Delete $what? This can't be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                store.delete(ids)
                if (selectMode) { selectMode = false; selected.clear() }
                refresh()
            }.show()
    }

    // ── new canvas ───────────────────────────────────────────────────────────────

    /** One size row of the ibis-style "New" sheet. */
    private class Preset(
        val label: String, val w: Int, val h: Int,
        val dpi: Int? = null,
        val square: Boolean = false,   // caret offers 1K / 2K / 4K instead of portrait / landscape
        val fixed: Boolean = false,    // plain size text on the right, no caret
        val print: Boolean = false     // solid page icon instead of dashed frame
    )

    private val illustrationPresets = listOf(
        Preset("HD (Quality)", 1440, 3200),
        Preset("1 : 1 (2K)", 2048, 2048, square = true),
        Preset("3 : 4 (2K)", 1536, 2048),
        Preset("9 : 16 (2K)", 1080, 1920),
        Preset("X Header", 1500, 500, fixed = true),
        Preset("Chat Stamp", 370, 320, fixed = true),
        Preset("Vertical", 690, 4096, fixed = true)
    )
    private val printPresets = listOf(
        Preset("Postcard (JP)", 1181, 1748, dpi = 300, print = true),
        Preset("A4", 1240, 1754, dpi = 150, print = true),
        Preset("A5", 874, 1240, dpi = 150, print = true),
        Preset("B4", 1476, 2085, dpi = 150, print = true)
    )

    private val prefs by lazy { getSharedPreferences("ava_gallery_prefs", MODE_PRIVATE) }
    private val REQ_PICTURE = 701

    private fun showNewDialog() {
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val rowBg = Color.rgb(232, 232, 232)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun addRow(v: View) {
            list.addView(v, LinearLayout.LayoutParams(-1, dp(46)))
            list.addView(View(this).apply { setBackgroundColor(Color.rgb(205, 205, 205)) }, LinearLayout.LayoutParams(-1, 1))
        }
        fun addSection(title: String) {
            list.addView(TextView(this).apply {
                text = title; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.rgb(74, 74, 74)); setPadding(dp(14), 0, dp(10), 0)
            }, LinearLayout.LayoutParams(-1, dp(34)))
        }
        fun create(w: Int, h: Int) { dlg.dismiss(); createAndOpen(w, h) }

        // Import Picture
        addRow(sheetRow(ShapeIcon(this, ShapeIcon.CAMERA, 1f), "Import Picture", null) { dlg.dismiss(); pickPicture() })

        addSection("Illustration")

        // Custom (row creates with the saved size, pencil edits it)
        val cw = prefs.getInt("custom_w", 2000); val ch = prefs.getInt("custom_h", 2000)
        addRow(sheetRow(ShapeIcon(this, ShapeIcon.DASHED, 1f), "Custom",
            pill("$cw x $ch", GlyphIcon.PENCIL) { dlg.dismiss(); showCustomSize() }) { create(cw, ch) })

        illustrationPresets.forEach { pr -> addRow(presetRow(pr, ::create)) }

        addSection("For Printing")
        addRow(sheetRow(ShapeIcon(this, ShapeIcon.SOLID, 0.72f), "Manga Manuscript", null) { create(2150, 3035) })
        printPresets.forEach { pr -> addRow(presetRow(pr, ::create)) }

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            background = GradientDrawable().apply { setColor(rowBg); cornerRadius = dp(12).toFloat() }
            clipToOutline = true
            addView(list)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
            addView(TextView(context).apply { text = "New"; textSize = 22f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(GlyphIcon(context, GlyphIcon.CLOSE, Color.WHITE).apply { setOnClickListener { dlg.dismiss() } }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.rgb(22, 22, 22)); cornerRadius = dp(24).toFloat() }
            setPadding(dp(10), dp(6), dp(10), dp(10))
            addView(header, LinearLayout.LayoutParams(-1, dp(52)))
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        val frame = FrameLayout(this).apply {
            addView(panel, FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
        }
        dlg.setContentView(frame)
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.92f).toInt())
            setGravity(Gravity.BOTTOM)
        }
        dlg.show()
    }

    private fun presetRow(pr: Preset, create: (Int, Int) -> Unit): View {
        val aspect = pr.w.toFloat() / pr.h
        val icon = ShapeIcon(this, if (pr.print) ShapeIcon.SOLID else ShapeIcon.DASHED, aspect)
        if (pr.fixed) {
            val size = TextView(this).apply { text = "${pr.w} x ${pr.h}"; textSize = 18f; setTextColor(ink); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), 0) }
            return sheetRow(icon, pr.label, size) { create(pr.w, pr.h) }
        }
        val pillText = if (pr.dpi != null) "${pr.dpi} dpi  ${pr.w} x ${pr.h}" else "${pr.w} x ${pr.h}"
        val pillView = pill(pillText, GlyphIcon.CHEVRON) {
            val opts: List<Triple<String, Int, Int>> = if (pr.square) listOf(
                Triple("1K   1024 x 1024", 1024, 1024), Triple("2K   2048 x 2048", 2048, 2048), Triple("4K   4096 x 4096", 4096, 4096)
            ) else {
                val short = minOf(pr.w, pr.h); val long = maxOf(pr.w, pr.h)
                listOf(Triple("Portrait   $short x $long", short, long), Triple("Landscape   $long x $short", long, short))
            }
            dialog().setTitle(pr.label)
                .setItems(opts.map { it.first }.toTypedArray()) { _, which -> create(opts[which].second, opts[which].third) }
                .show()
        }
        return sheetRow(icon, pr.label, pillView) { create(pr.w, pr.h) }
    }

    private fun sheetRow(icon: View, label: String, right: View?, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), 0, dp(10), 0)
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(Color.rgb(212, 212, 212)))
            addState(intArrayOf(), ColorDrawable(Color.rgb(232, 232, 232)))
        }
        addView(icon, LinearLayout.LayoutParams(dp(44), dp(44)))
        addView(TextView(context).apply { text = label; textSize = 18f; setTextColor(ink); setPadding(dp(10), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        if (right != null) addView(right, LinearLayout.LayoutParams(-2, dp(38)))
        setOnClickListener { onClick() }
    }

    private fun pill(value: String, glyph: Int, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(10).toFloat() }
        setPadding(dp(14), 0, dp(8), 0)
        addView(TextView(context).apply { text = value; textSize = 18f; setTextColor(ink); setSingleLine() })
        addView(GlyphIcon(context, glyph, Color.rgb(110, 110, 110)), LinearLayout.LayoutParams(dp(28), dp(28)).apply { leftMargin = dp(6) })
        setOnClickListener { onClick() }
    }

    private fun pickPicture() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, REQ_PICTURE)
    }

    @Deprecated("Uses the Android document picker for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICTURE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            Toast.makeText(this, "Could not read this picture", Toast.LENGTH_LONG).show(); return
        }
        val scale = minOf(1f, 8192f / maxOf(bounds.outWidth, bounds.outHeight))
        val w = (bounds.outWidth * scale).toInt().coerceIn(64, 8192)
        val h = (bounds.outHeight * scale).toInt().coerceIn(64, 8192)
        val entry = store.create(w, h, Color.WHITE)
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(GalleryStore.EXTRA_ID, entry.id)
            .putExtra(GalleryStore.EXTRA_MODE, GalleryStore.MODE_NEW)
            .putExtra(GalleryStore.EXTRA_IMPORT_URI, uri.toString()))
    }

    private fun showCustomSize() {
        fun field(hint: String, value: String) = EditText(this).apply {
            this.hint = hint; setText(value); setSingleLine(); inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(4)); gravity = Gravity.CENTER
        }
        val w = field("Width", prefs.getInt("custom_w", 2000).toString())
        val h = field("Height", prefs.getInt("custom_h", 2000).toString())
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(w, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply { text = "×"; textSize = 20f; setPadding(dp(10), 0, dp(10), 0); setTextColor(Color.WHITE) })
            addView(h, LinearLayout.LayoutParams(0, -2, 1f))
        }
        dialog().setTitle("Custom size (64–8192 px)").setView(row)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create") { _, _ ->
                val wi = w.text.toString().toIntOrNull()
                val hi = h.text.toString().toIntOrNull()
                if (wi == null || hi == null || wi !in 64..8192 || hi !in 64..8192) {
                    Toast.makeText(this, "Enter sizes between 64 and 8192", Toast.LENGTH_SHORT).show()
                } else { prefs.edit().putInt("custom_w", wi).putInt("custom_h", hi).apply(); createAndOpen(wi, hi) }
            }.show()
    }

    private fun createAndOpen(width: Int, height: Int) {
        val entry = store.create(width, height, Color.WHITE)
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(GalleryStore.EXTRA_ID, entry.id)
            .putExtra(GalleryStore.EXTRA_MODE, GalleryStore.MODE_NEW))
    }

    private fun dialog() = AlertDialog.Builder(ContextThemeWrapper(this, AppUiTheme.alertDialogStyle()))
}


/** Small vector-style icons used by the Gallery artwork action sheet. */
private class ActionGlyphView(context: Context, private val kind: Int, private val tint: Int) : View(context) {
    companion object { const val EDIT = 1; const val RENAME = 2; const val DUPLICATE = 3; const val DELETE = 4 }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f; val cy = height / 2f
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 11f * d, 11f * d,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(28, Color.red(tint), Color.green(tint), Color.blue(tint)); style = Paint.Style.FILL })
        when (kind) {
            EDIT -> {
                c.drawLine(cx - 7*d, cy + 6*d, cx + 5*d, cy - 6*d, p)
                c.drawLine(cx + 3*d, cy - 8*d, cx + 8*d, cy - 3*d, p)
                c.drawLine(cx - 8*d, cy + 9*d, cx - 2*d, cy + 8*d, p)
            }
            RENAME -> {
                c.drawRoundRect(cx - 8*d, cy - 6*d, cx + 8*d, cy + 6*d, 3*d, 3*d, p)
                c.drawLine(cx - 5*d, cy - 2*d, cx + 5*d, cy - 2*d, p)
                c.drawLine(cx - 5*d, cy + 2*d, cx + 2*d, cy + 2*d, p)
            }
            DUPLICATE -> {
                c.drawRoundRect(cx - 7*d, cy - 8*d, cx + 5*d, cy + 5*d, 2*d, 2*d, p)
                c.drawRoundRect(cx - 3*d, cy - 4*d, cx + 9*d, cy + 8*d, 2*d, 2*d, p)
            }
            DELETE -> {
                c.drawLine(cx - 7*d, cy - 6*d, cx + 7*d, cy - 6*d, p)
                c.drawLine(cx - 4*d, cy - 9*d, cx + 4*d, cy - 9*d, p)
                c.drawRoundRect(cx - 5*d, cy - 4*d, cx + 5*d, cy + 8*d, 2*d, 2*d, p)
                c.drawLine(cx - 2*d, cy - 1*d, cx - 2*d, cy + 5*d, p)
                c.drawLine(cx + 2*d, cy - 1*d, cx + 2*d, cy + 5*d, p)
            }
        }
    }
}

/** Small drawn icons for the ibis-style "New" sheet (no image assets needed). */
private class ShapeIcon(context: Context, private val kind: Int, private val aspect: Float) : View(context) {
    companion object { const val DASHED = 0; const val SOLID = 1; const val CAMERA = 2 }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val cw = width.toFloat(); val ch = height.toFloat()
        if (kind == CAMERA) {
            val bw = cw - 14 * d; val bh = bw * 0.72f
            val l = (cw - bw) / 2; val t = (ch - bh) / 2 + 2 * d
            paint.style = Paint.Style.FILL; paint.color = Color.BLACK
            c.drawRoundRect(l, t, l + bw, t + bh, 4 * d, 4 * d, paint)
            c.drawRect(l + bw * 0.28f, t - 4 * d, l + bw * 0.62f, t + 2 * d, paint)
            paint.color = Color.rgb(232, 232, 232); c.drawCircle(cw / 2, t + bh / 2, bh * 0.30f, paint)
            paint.color = Color.BLACK; c.drawCircle(cw / 2, t + bh / 2, bh * 0.20f, paint)
            return
        }
        val box = minOf(cw, ch) - 12 * d
        val w: Float; val h: Float
        if (aspect >= 1f) { w = box; h = (box / aspect).coerceAtLeast(9 * d) } else { h = box; w = (box * aspect).coerceAtLeast(9 * d) }
        val l = (cw - w) / 2; val t = (ch - h) / 2
        paint.style = Paint.Style.STROKE; paint.color = Color.rgb(25, 25, 25); paint.strokeWidth = 2.6f * d
        paint.pathEffect = if (kind == DASHED) DashPathEffect(floatArrayOf(5 * d, 3.5f * d), 0f) else null
        c.drawRect(l, t, l + w, t + h, paint)
    }
}

/** Pencil / chevron / close glyphs drawn with paths so they look the same on every device. */
private class GlyphIcon(context: Context, private val kind: Int, private val color: Int = Color.rgb(110, 110, 110)) : View(context) {
    companion object { const val PENCIL = 1; const val CHEVRON = 2; const val CLOSE = 3 }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f; val cy = height / 2f
        paint.style = Paint.Style.STROKE; paint.color = color; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        when (kind) {
            CHEVRON -> { paint.strokeWidth = 2.6f * d; val p = Path(); p.moveTo(cx - 7 * d, cy + 3.5f * d); p.lineTo(cx, cy - 3.5f * d); p.lineTo(cx + 7 * d, cy + 3.5f * d); c.drawPath(p, paint) }
            PENCIL -> { paint.strokeWidth = 4f * d; c.drawLine(cx - 6 * d, cy + 6 * d, cx + 6 * d, cy - 6 * d, paint)
                paint.strokeWidth = 2f * d; c.drawLine(cx - 9 * d, cy + 9 * d, cx - 4 * d, cy + 9 * d, paint) }
            else -> { paint.strokeWidth = 3f * d; val r = 8 * d
                c.drawLine(cx - r, cy - r, cx + r, cy + r, paint); c.drawLine(cx - r, cy + r, cx + r, cy - r, paint) }
        }
    }
}
