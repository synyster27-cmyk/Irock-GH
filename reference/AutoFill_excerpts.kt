// EXCERPTS: Auto Layer Setup + Auto-Fill from Hints (moved from the old app). Reference only - not compiled.
// Needs tools/BucketFill.kt, layer roles (ROLE_LINE_ART / ROLE_HINTS / ROLE_BASE_FILL) and PaintLayer from CanvasElements.kt.
// Old fixed parameters: fillTolerancePct = 20, fillGrowPx = 2 (tolerance*2 and grow>=2 are used).

// ───── MemeCanvasView.kt lines 1245-1359 (+ role consts at lines 49-56, FILL_LAYER_LABEL at 52) ─────
import com.memelab.editor.tools.EraserShape
import com.memelab.editor.tools.EraserShapeMode

private const val FILL_LAYER_LABEL = "Fill"
private const val ROLE_LINE_ART = "line_art"
private const val ROLE_SHADING = "shading"
private const val ROLE_HINTS = "color_hints"
private const val ROLE_BASE_FILL = "base_fill"

    // ── Auto Layer Setup / Auto-Fill from Hints ───────────────────────────────────────────────
    private fun findBaseFill(w: Int, h: Int): PaintLayer? =
        (elements.firstOrNull { it is PaintLayer && it.role == ROLE_BASE_FILL } as? PaintLayer)
            ?.takeIf { it.bitmap.width == w && it.bitmap.height == h }

    private fun roleLayer(role: String): PaintLayer? =
        elements.firstOrNull { it is PaintLayer && it.role == role } as? PaintLayer

    /**
     * Creates the four colouring layers on top of the stack, top to bottom: Line Art, Shading (Multiply, clipped to Base Fill),
     * Color Hints, Base Fill. Line Art becomes the active layer. Returns false (and creates nothing) if they already exist.
     */
    fun autoLayerSetup(): Boolean {
        val existing = roleLayer(ROLE_LINE_ART)
        if (elements.any { it is PaintLayer && it.role != null }) {
            existing?.let { activateLayer(elements.indexOf(it)) }
            onLayersChanged?.invoke()
            invalidate()
            return false
        }
        saveState()
        fun make(label: String, role: String, multiply: Boolean = false, clip: Boolean = false) =
            PaintLayer(bitmap = createBlankCanvasBitmap(), label = label, role = role, multiply = multiply, clipToBase = clip)
        elements.add(make("Base Fill", ROLE_BASE_FILL))
        elements.add(make("Color Hints", ROLE_HINTS))
        elements.add(make("Shading", ROLE_SHADING, multiply = true, clip = true))
        elements.add(make("Line Art", ROLE_LINE_ART))
        activateLayer(elements.lastIndex)
        onLayersChanged?.invoke()
        invalidate()
        return true
    }

    enum class AutoFillStatus { OK, NEEDS_SETUP, NO_HINTS, BUSY, CHANGED, FAILED }
    class AutoFillResult(val status: AutoFillStatus, val filled: Int = 0, val skipped: Int = 0)

    @Volatile private var autoFillBusy = false

    /**
     * Reads the outlines on Line Art and the coloured dots on Color Hints, and fills every region that has a dot with that dot's
     * colour on Base Fill (colour tucks under the outline, so no white edges). Heavy work runs on a background thread; the
     * result is applied on the main thread as one undo step, and the hints layer is hidden afterwards so the dots don't show.
     * [onResult] is always called on the main thread.
     */
    fun autoFillFromHints(onResult: (AutoFillResult) -> Unit) {
        if (autoFillBusy) { onResult(AutoFillResult(AutoFillStatus.BUSY)); return }
        val line = roleLayer(ROLE_LINE_ART)
        val hints = roleLayer(ROLE_HINTS)
        val base = roleLayer(ROLE_BASE_FILL)
        if (line == null || hints == null || base == null) { onResult(AutoFillResult(AutoFillStatus.NEEDS_SETUP)); return }
        val w = line.bitmap.width
        val h = line.bitmap.height
        if (hints.bitmap.width != w || hints.bitmap.height != h || base.bitmap.width != w || base.bitmap.height != h) {
            onResult(AutoFillResult(AutoFillStatus.NEEDS_SETUP)); return
        }

        val linePx = IntArray(w * h).also { line.bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        val hintPx = IntArray(w * h).also { hints.bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        val grow = fillGrowPx.coerceAtLeast(2)
        val tol = fillTolerancePct * 2
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        autoFillBusy = true

        Thread {
            var work: Bitmap? = null
            try {
                val scan = com.memelab.editor.tools.BucketFill.findHintSeeds(hintPx, linePx, w, h)
                if (scan.seeds.isEmpty()) {
                    main.post { autoFillBusy = false; onResult(AutoFillResult(AutoFillStatus.NO_HINTS, 0, scan.rejected)) }
                    return@Thread
                }
                val painted = ByteArray(w * h)
                val copy = base.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                work = copy
                var filled = 0
                var skipped = scan.rejected
                for (seed in scan.seeds) {
                    if (painted[seed.y * w + seed.x].toInt() != 0) { skipped++; continue }   // region already has a colour
                    val region = com.memelab.editor.tools.BucketFill.findRegion(linePx, w, h, seed.x, seed.y, tol, grow)
                    if (region == null) { skipped++; continue }
                    com.memelab.editor.tools.BucketFill.paint(copy, region, seed.color, 255)
                    for (y in region.top..region.bottom) {
                        val row = y * w
                        for (x in region.left..region.right) if (region.mask[row + x].toInt() != 0) painted[row + x] = 1
                    }
                    filled++
                }
                val f = filled
                val sk = skipped
                main.post {
                    autoFillBusy = false
                    val stillThere = elements.contains(base) && elements.contains(hints) &&
                        base.bitmap.width == w && base.bitmap.height == h
                    if (!stillThere) {
                        copy.recycle()
                        onResult(AutoFillResult(AutoFillStatus.CHANGED))
                    } else {
                        saveState()
                        val replace = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
                        Canvas(base.bitmap).drawBitmap(copy, 0f, 0f, replace)
                        copy.recycle()
                        base.visible = true
                        hints.visible = false
                        onLayersChanged?.invoke()
                        invalidate()
                        onResult(AutoFillResult(AutoFillStatus.OK, f, sk))
                    }
                }
            } catch (t: Throwable) {
                work?.recycle()
                main.post { autoFillBusy = false; onResult(AutoFillResult(AutoFillStatus.FAILED)) }
            }
        }.start()
    }

// ───── MainActivity.kt: runAutoLayerSetup / runAutoFillFromHints (1148-1174) and the Layers-panel buttons (1828-1840) ─────
    private fun runAutoLayerSetup() {
        if (editor.autoLayerSetup()) {
            selectBrushStyle(BrushStyle.PRO_PEN)
            Studio.toast(this, "4 layers ready. Draw your outline on Line Art with the Pro Pen")
        } else {
            Studio.toast(this, "Those layers already exist. Line Art selected")
        }
    }

    private fun runAutoFillFromHints() {
        editor.autoFillFromHints { r ->
            val msg = when (r.status) {
                MemeCanvasView.AutoFillStatus.OK ->
                    "Filled ${r.filled} region${if (r.filled == 1) "" else "s"}" +
                        (if (r.skipped > 0) " (${r.skipped} dot${if (r.skipped == 1) "" else "s"} skipped)" else "") +
                        ". Color Hints hidden"
                MemeCanvasView.AutoFillStatus.NEEDS_SETUP -> "Tap Auto Layer Setup first"
                MemeCanvasView.AutoFillStatus.NO_HINTS ->
                    if (r.skipped > 0) "Dots sit on the outline. Put each dot inside a region"
                    else "No colour dots found on Color Hints"
                MemeCanvasView.AutoFillStatus.BUSY -> "Still filling, one moment"
                MemeCanvasView.AutoFillStatus.CHANGED -> "Layers changed while filling. Try again"
                MemeCanvasView.AutoFillStatus.FAILED -> "Could not auto-fill (out of memory?)"
            }
            Studio.toast(this, msg)
        }
    }

            // Colouring helpers: build the 4 layers, then fill every hinted region in one go.
            val autoRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val setupBtn = Studio.chip(this@MainActivity, "Auto Layer Setup", false, 34) { runAutoLayerSetup() }
            val autoFillBtn = Studio.chip(this@MainActivity, "Auto-Fill from Hints", false, 34) { runAutoFillFromHints() }
            autoRow.addView(setupBtn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(6) })
            autoRow.addView(autoFillBtn, LinearLayout.LayoutParams(0, dp(34), 1f))
            addView(
                autoRow,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
