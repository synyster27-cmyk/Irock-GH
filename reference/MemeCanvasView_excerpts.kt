// EXCERPTS from MemeCanvasView.kt (original line numbers shown). Reference only - not compiled.

// ───── MemeCanvasView.kt lines 100-110 ─────
    private var eraser = EraserSettings()

    // Smudge tool: drags real pixels around inside the active photo/paint layer.
    private var smudge = SmudgeSettings()
    private var soften = SmudgeSettings(size = 36f, strength = 50, hardness = 50)
    private var smudgeStroker: PixelStroker? = null
    private var softenMode = false
    private var smudgeTargetIndex: Int? = null
    private var smudgeUndoPushed = false
    /** Fired when the user tries to smudge something that has no pixels to drag (e.g. text). */
    var onSmudgeUnavailable: ((String) -> Unit)? = null

// ───── MemeCanvasView.kt lines 294-424 ─────
    // Independent raster selection layer. ALPHA_8 stores one coverage byte per canvas pixel.
    private var selectionEditing = false
    private var selectionOverlayVisible = true
    private var selectionRestrictionEnabled = false
    private var selectionMaskBitmap: Bitmap? = null
    private var selectionMaskCanvas: Canvas? = null
    private var selectionBoundaryCache: Path? = null
    private var hasActiveSelection = false
    private var selectionEraseMode = false
    private var selectionStrokeWidth = 44f
    private var selectionStrokeInProgress = false
    private var selectionStrokePath: Path? = null
    private data class SelectionSnapshot(val compressed: ByteArray, val width: Int, val height: Int, val hasContent: Boolean)
    private val selectionUndo = ArrayDeque<SelectionSnapshot>()
    private val selectionRedo = ArrayDeque<SelectionSnapshot>()
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND; strokeWidth = selectionStrokeWidth
    }
    private val selectionOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; alpha = 110
        colorFilter = PorterDuffColorFilter(Color.rgb(35, 145, 255), PorterDuff.Mode.SRC_IN)
    }
    private val selectionDashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(7f, 5f), 0f)
    }
    private fun ensureSelectionMask() {
        if (width <= 0 || height <= 0) return
        if (selectionMaskBitmap?.let { !it.isRecycled && it.width == width && it.height == height } == true) return
        selectionMaskBitmap?.takeIf { !it.isRecycled }?.recycle()
        selectionMaskBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        selectionMaskCanvas = Canvas(selectionMaskBitmap!!)
        hasActiveSelection = false
    }
    private fun maskBytes(bitmap: Bitmap): ByteArray {
        val raw = ByteBuffer.allocate(bitmap.rowBytes * bitmap.height)
        bitmap.copyPixelsToBuffer(raw)
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(raw.array()) }
        return out.toByteArray()
    }
    private fun restoreMask(snapshot: SelectionSnapshot) {
        ensureSelectionMask(); val b = selectionMaskBitmap ?: return
        val decoded = InflaterInputStream(ByteArrayInputStream(snapshot.compressed)).use { it.readBytes() }
        val raw = ByteBuffer.wrap(decoded)
        b.eraseColor(Color.TRANSPARENT)
        b.copyPixelsFromBuffer(raw)
        hasActiveSelection = snapshot.hasContent
        invalidate()
    }
    private fun saveSelectionUndo() {
        ensureSelectionMask(); val b = selectionMaskBitmap ?: return
        selectionUndo.addLast(SelectionSnapshot(maskBytes(b), b.width, b.height, hasActiveSelection))
        while (selectionUndo.size > 30) selectionUndo.removeFirst()
        selectionRedo.clear()
    }
    fun undoSelection(): Boolean {
        if (selectionUndo.isEmpty()) return false
        val b = selectionMaskBitmap ?: return false
        selectionRedo.addLast(SelectionSnapshot(maskBytes(b), b.width, b.height, hasActiveSelection))
        restoreMask(selectionUndo.removeLast()); return true
    }
    fun redoSelection(): Boolean {
        if (selectionRedo.isEmpty()) return false
        val b = selectionMaskBitmap ?: return false
        selectionUndo.addLast(SelectionSnapshot(maskBytes(b), b.width, b.height, hasActiveSelection))
        restoreMask(selectionRedo.removeLast()); return true
    }
    fun setSelectionEraseMode(enabled: Boolean) { selectionEraseMode = enabled; invalidate() }
    fun isSelectionEraseMode(): Boolean = selectionEraseMode
    private fun refreshSelectionHasContent() {
        val b = selectionMaskBitmap ?: run { hasActiveSelection = false; return }
        val buf = ByteBuffer.allocate(b.rowBytes * b.height); b.copyPixelsToBuffer(buf)
        hasActiveSelection = buf.array().any { (it.toInt() and 255) != 0 }
        selectionBoundaryCache = null
    }
    private fun applySelectionStroke(stroke: Path) {
        ensureSelectionMask(); val c = selectionMaskCanvas ?: return
        selectionPaint.style = Paint.Style.STROKE
        selectionPaint.strokeWidth = brushSize
        selectionPaint.alpha = (brushOpacity * 255 / 100).coerceIn(0, 255)
        selectionPaint.maskFilter = if (strokeBlurRadius > 0f) BlurMaskFilter(strokeBlurRadius, BlurMaskFilter.Blur.NORMAL) else null
        val erase = selectionEraseMode || tool == EditorTool.ERASER
        selectionPaint.xfermode = if (erase) PorterDuffXfermode(PorterDuff.Mode.DST_OUT) else null
        c.drawPath(stroke, selectionPaint)
        selectionPaint.xfermode = null
        selectionPaint.maskFilter = null
        selectionPaint.alpha = 255
        selectionPaint.strokeWidth = selectionStrokeWidth
        selectionPaint.style = Paint.Style.STROKE
        refreshSelectionHasContent()
    }
    fun setSelectionEditing(enabled: Boolean) { selectionEditing = enabled; ensureSelectionMask(); invalidate() }
    fun isSelectionEditing(): Boolean = selectionEditing
    fun setSelectionOverlayVisible(visible: Boolean) { selectionOverlayVisible = visible; invalidate() }
    fun isSelectionOverlayVisible(): Boolean = selectionOverlayVisible
    fun setSelectionRestrictionEnabled(enabled: Boolean) { selectionRestrictionEnabled = enabled; invalidate() }
    fun isSelectionRestrictionEnabled(): Boolean = selectionRestrictionEnabled
    fun clearSelectionLayer() {
        if (hasActiveSelection) saveSelectionUndo()
        ensureSelectionMask(); selectionMaskBitmap?.eraseColor(Color.TRANSPARENT)
        selectionStrokeInProgress = false; hasActiveSelection = false; selectionBoundaryCache = null; invalidate()
    }
    fun saveSelectionMask(file: File): Boolean {
        val b = selectionMaskBitmap ?: return false
        return try {
            val temp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(temp).use { out -> check(b.compress(Bitmap.CompressFormat.PNG, 100, out)); out.flush() }
            if (file.exists()) file.delete(); temp.renameTo(file)
        } catch (_: Throwable) { false }
    }
    fun loadSelectionMask(file: File): Boolean {
        if (!file.isFile || width <= 0 || height <= 0) return false
        val decoded = try { BitmapFactory.decodeFile(file.absolutePath) } catch (_: Throwable) { null } ?: return false
        return try {
            ensureSelectionMask(); val b = selectionMaskBitmap ?: return false
            val c = selectionMaskCanvas ?: return false
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val p = Paint(Paint.FILTER_BITMAP_FLAG)
            c.drawBitmap(decoded, null, Rect(0, 0, width, height), p)
            refreshSelectionHasContent(); selectionUndo.clear(); selectionRedo.clear(); invalidate(); true
        } catch (_: Throwable) { false } finally { decoded.recycle() }
    }
    fun invertSelectionLayer() {
        ensureSelectionMask(); val b = selectionMaskBitmap ?: return
        saveSelectionUndo()
        val buf = ByteBuffer.allocate(b.rowBytes * b.height); b.copyPixelsToBuffer(buf)
        val bytes = buf.array(); for (i in bytes.indices) bytes[i] = (255 - (bytes[i].toInt() and 255)).toByte()
        b.copyPixelsFromBuffer(ByteBuffer.wrap(bytes)); refreshSelectionHasContent(); invalidate()
    }

// ───── MemeCanvasView.kt lines 999-1244 ─────
    // ── Magic Wand: contiguous colour selection using the shared flood-fill engine. ──
    private var wandDownX = 0f
    private var wandDownY = 0f
    private var wandTapValid = false

    private fun handleMagicWandTouch(event: MotionEvent, x: Float, y: Float): Boolean {
        val slop = 12f * resources.displayMetrics.density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { wandDownX = x; wandDownY = y; wandTapValid = true }
            MotionEvent.ACTION_POINTER_DOWN -> wandTapValid = false
            MotionEvent.ACTION_MOVE -> if (hypot(x - wandDownX, y - wandDownY) > slop) wandTapValid = false
            MotionEvent.ACTION_UP -> {
                if (wandTapValid && event.pointerCount == 1) applyMagicWandSelection(x, y)
                wandTapValid = false
            }
            MotionEvent.ACTION_CANCEL -> wandTapValid = false
        }
        return true
    }

    private fun applyMagicWandSelection(x: Float, y: Float) {
        if (width <= 0 || height <= 0) return
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.drawColor(Color.WHITE)
        renderArtwork(c, includeSelectionGuides = false)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()
        val region = com.memelab.editor.tools.BucketFill.findRegion(
            pixels, width, height, x.toInt(), y.toInt(), magicWandTolerance, 0
        ) ?: return

        saveSelectionUndo(); ensureSelectionMask()
        val mask = selectionMaskBitmap ?: return
        val stride = mask.rowBytes
        val byteCount = stride * mask.height
        val combined = ByteArray(byteCount)
        mask.copyPixelsToBuffer(ByteBuffer.wrap(combined))

        // Feather only the newly tapped region; never blur the accumulated mask.
        val added = ByteArray(byteCount)
        for (row in region.top..region.bottom) for (col in region.left..region.right) {
            if (region.mask[row * width + col].toInt() != 0) {
                added[row * stride + col] = 0xFF.toByte()
            }
        }
        val feathered = if (magicWandFeather > 0) {
            blurSelectionMask(added, width, height, stride, magicWandFeather)
        } else added

        // Union selections by retaining the strongest coverage at each pixel.
        for (row in 0 until mask.height) for (col in 0 until mask.width) {
            val i = row * stride + col
            if ((feathered[i].toInt() and 0xFF) > (combined[i].toInt() and 0xFF)) {
                combined[i] = feathered[i]
            }
        }
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(combined))
        refreshSelectionHasContent(); invalidate()
    }

    private fun fillSelectionFromTap(x: Float, y: Float) {
        if (width <= 0 || height <= 0) return
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap); c.drawColor(Color.WHITE); renderArtwork(c, includeSelectionGuides = false)
        val pixels = IntArray(width * height); bitmap.getPixels(pixels, 0, width, 0, 0, width, height); bitmap.recycle()
        val region = com.memelab.editor.tools.BucketFill.findRegion(
            pixels, width, height, x.toInt(), y.toInt(), fillTolerancePct * 2, fillGrowPx
        ) ?: return
        saveSelectionUndo(); ensureSelectionMask()
        val mask = selectionMaskBitmap ?: return
        val bytes = ByteBuffer.allocate(mask.rowBytes * mask.height); mask.copyPixelsToBuffer(bytes)
        val raw = bytes.array()
        for (yy in region.top..region.bottom) for (xx in region.left..region.right) {
            if (region.mask[yy * width + xx].toInt() != 0) raw[yy * mask.rowBytes + xx] = 0xFF.toByte()
        }
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(raw)); refreshSelectionHasContent(); invalidate()
    }

    // ── Bucket Fill ───────────────────────────────────────────────────────────────────────────
    private fun blurSelectionMask(source: ByteArray, width: Int, height: Int, stride: Int, radius: Int): ByteArray {
        val r = radius.coerceIn(1, 20)
        val sigma = max(0.5f, r / 2f)
        val weights = FloatArray(r * 2 + 1) { i ->
            val k = i - r
            kotlin.math.exp(-(k * k) / (2f * sigma * sigma))
        }
        val horizontal = source.copyOf()
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            var weightSum = 0f
            for (k in -r..r) {
                val xx = x + k
                if (xx in 0 until width) {
                    val weight = weights[k + r]
                    sum += (source[y * stride + xx].toInt() and 0xFF) * weight
                    weightSum += weight
                }
            }
            horizontal[y * stride + x] = (sum / weightSum).toInt().coerceIn(0, 255).toByte()
        }
        val output = horizontal.copyOf()
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            var weightSum = 0f
            for (k in -r..r) {
                val yy = y + k
                if (yy in 0 until height) {
                    val weight = weights[k + r]
                    sum += (horizontal[yy * stride + x].toInt() and 0xFF) * weight
                    weightSum += weight
                }
            }
            output[y * stride + x] = (sum / weightSum).toInt().coerceIn(0, 255).toByte()
        }
        return output
    }

    private var fillTolerancePct = 20
    private var magicWandTolerance = 30
    private var magicWandFeather = 0
    fun setMagicWandTolerance(value: Int) { magicWandTolerance = value.coerceIn(0, 255) }
    fun getMagicWandFeather(): Int = magicWandFeather
    fun setMagicWandFeather(value: Int) { magicWandFeather = value.coerceIn(0, 20) }
    fun getMagicWandTolerance(): Int = magicWandTolerance
    private var fillGrowPx = 2
    private var fillBelowLines = true
    private var fillDownX = 0f
    private var fillDownY = 0f
    private var fillTapValid = false

    fun setFillTolerance(pct: Int) { fillTolerancePct = pct.coerceIn(0, 100) }
    fun setFillGrow(px: Int) { fillGrowPx = px.coerceIn(0, com.memelab.editor.tools.BucketFill.MAX_GROW) }
    fun setFillBelowLines(enabled: Boolean) { fillBelowLines = enabled }
    fun isFillBelowLines(): Boolean = fillBelowLines

    private fun handleFillTouch(event: MotionEvent, x: Float, y: Float): Boolean {
        val slop = 12f * resources.displayMetrics.density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { fillDownX = x; fillDownY = y; fillTapValid = true }
            MotionEvent.ACTION_POINTER_DOWN -> fillTapValid = false
            MotionEvent.ACTION_MOVE -> if (hypot(x - fillDownX, y - fillDownY) > slop) fillTapValid = false
            MotionEvent.ACTION_UP -> {
                if (fillTapValid && event.pointerCount == 1) performBucketFill(x, y)
                fillTapValid = false
            }
            MotionEvent.ACTION_CANCEL -> fillTapValid = false
        }
        return true
    }

    /**
     * Fills the region under the tap. With a paint layer active the outline is read from that layer; "fill below lines" puts
     * the colour on a separate "Fill" layer underneath (outline stays untouched on top). With any other layer active the
     * region is found on the flattened artwork and the colour goes on a "Fill" layer on top.
     */
    private fun performBucketFill(x: Float, y: Float) {
        if (width <= 0 || height <= 0) return
        val activeIdx = activeLayerIndex
        val line = activeIdx?.let { elements.getOrNull(it) as? PaintLayer }

        val srcW: Int
        val srcH: Int
        val pixels: IntArray
        if (line != null) {
            srcW = line.bitmap.width; srcH = line.bitmap.height
            pixels = IntArray(srcW * srcH)
            line.bitmap.getPixels(pixels, 0, srcW, 0, 0, srcW, srcH)
        } else {
            srcW = maxOf(width, 720); srcH = maxOf(height, 720)
            val flat = Bitmap.createBitmap(srcW, srcH, Bitmap.Config.ARGB_8888)
            val c = Canvas(flat)
            c.drawColor(Color.WHITE)
            c.scale(srcW / width.toFloat(), srcH / height.toFloat())
            renderArtwork(c, includeSelectionGuides = false)
            pixels = IntArray(srcW * srcH)
            flat.getPixels(pixels, 0, srcW, 0, 0, srcW, srcH)
            flat.recycle()
        }

        val sx = (x * srcW / width).toInt()
        val sy = (y * srcH / height).toInt()
        val region = com.memelab.editor.tools.BucketFill.findRegion(
            pixels, srcW, srcH, sx, sy, tolerance = fillTolerancePct * 2, growPx = fillGrowPx
        ) ?: return

        // Apply the independent Selection Layer to the fill result in source-bitmap
        // coordinates. The flood-fill engine still finds the natural colour region,
        // but pixels outside the selection are removed before anything is committed.
        var selectionCoverage: ByteArray? = null
        if (selectionRestrictionEnabled && hasActiveSelection) {
            val mask = selectionMaskBitmap ?: return
            val coverage = ByteArray(srcW * srcH)
            var kept = 0
            for (ry in region.top..region.bottom) for (rx in region.left..region.right) {
                val pos = ry * srcW + rx
                if (region.mask[pos].toInt() != 0) {
                    val mx = (rx * width.toFloat() / srcW).toInt().coerceIn(0, mask.width - 1)
                    val my = (ry * height.toFloat() / srcH).toInt().coerceIn(0, mask.height - 1)
                    val alpha = mask.getPixel(mx, my) ushr 24
                    coverage[pos] = alpha.toByte()
                    region.mask[pos] = if (alpha > 0) 1 else 0
                    if (alpha > 0) kept++
                }
            }
            if (kept == 0) return
            selectionCoverage = coverage
        }

        saveState()
        val destLayer: PaintLayer = when {
            line != null && fillBelowLines && line.role == ROLE_LINE_ART && findBaseFill(srcW, srcH) != null ->
                findBaseFill(srcW, srcH)!!               // Auto Layer Setup: colour goes on Base Fill
            line != null && fillBelowLines -> {
                val idx = activeIdx!!
                val below = elements.getOrNull(idx - 1) as? PaintLayer
                if (below != null && below.label == FILL_LAYER_LABEL && below.bitmap.width == srcW && below.bitmap.height == srcH) {
                    below
                } else {
                    val created = PaintLayer(bitmap = createBlankCanvasBitmap(), label = FILL_LAYER_LABEL)
                    elements.add(idx, created)          // directly under the outline layer
                    activateLayer(idx + 1)              // the outline layer stays the active one
                    created
                }
            }
            line != null -> line                        // fill straight onto the active paint layer
            else -> {
                val top = elements.lastOrNull() as? PaintLayer
                if (top != null && top.label == FILL_LAYER_LABEL && top.bitmap.width == srcW && top.bitmap.height == srcH) {
                    top
                } else {
                    val created = PaintLayer(bitmap = createBlankCanvasBitmap(), label = FILL_LAYER_LABEL)
                    elements.add(created)
                    activateLayer(elements.lastIndex)
                    created
                }
            }
        }
        if (destLayer.bitmap.width != srcW || destLayer.bitmap.height != srcH) return
        destLayer.isEmptyPlaceholder = false
        com.memelab.editor.tools.BucketFill.paint(destLayer.bitmap, region, color, brushOpacity * 255 / 100, selectionCoverage)
        onLayersChanged?.invoke()
        invalidate()
    }


// ───── MemeCanvasView.kt lines 1383-1401 ─────
    fun getSmudgeSettings(): SmudgeSettings = smudge

    fun setSmudgeSettings(settings: SmudgeSettings) {
        smudge = settings.sanitized()
        invalidate()
    }

    /** Smudge tool mode: false = drag pixels (Smudge), true = blur only the spot under the brush (Soften). */
    fun setSmudgeSoften(enabled: Boolean) { softenMode = enabled; invalidate() }
    fun getSoftenSettings(): SmudgeSettings = soften
    fun setSoftenSettings(settings: SmudgeSettings) { soften = settings.sanitized(); invalidate() }
    fun setSoftenSize(value: Float) { setSoftenSettings(soften.copy(size = value.coerceIn(5f, 200f))); if (eraserCursorHasPosition && tool == EditorTool.SMUDGE && softenMode) eraserCursorVisible = true; invalidate() }
    fun setSoftenStrength(value: Int) { setSoftenSettings(soften.copy(strength = value)) }

    fun getActiveLayerRole(): String? = (activeLayerIndex?.let { elements.getOrNull(it) } as? PaintLayer)?.role

    fun setSmudgeSize(value: Float) { setSmudgeSettings(smudge.copy(size = value)) }
    fun setSmudgeStrength(value: Int) { setSmudgeSettings(smudge.copy(strength = value)) }
    fun setSmudgeHardness(value: Int) { setSmudgeSettings(smudge.copy(hardness = value)) }

// ───── MemeCanvasView.kt lines 2165-2209 ─────
    /** Draws a stroke through the selection mask in the target layer's bitmap space.
     * The selection remains in view coordinates; an affine mapping is derived from
     * the same point mapper used by the stroke engine, so image/caption transforms
     * are respected as well as ordinary paint-layer scaling.
     */
    private fun drawStrokeWithSelectionClip(targetCanvas: Canvas, targetIndex: Int, bitmap: Bitmap, paint: Paint) {
        if (!selectionRestrictionEnabled || !hasActiveSelection) {
            targetCanvas.drawBitmap(bitmap, 0f, 0f, paint); return
        }
        val mask = selectionMaskBitmap ?: run { targetCanvas.drawBitmap(bitmap, 0f, 0f, paint); return }
        val p0 = mapStrokePoint(targetIndex, 0f, 0f) ?: return
        val px = mapStrokePoint(targetIndex, width.toFloat(), 0f) ?: return
        val py = mapStrokePoint(targetIndex, 0f, height.toFloat()) ?: return
        val src = floatArrayOf(0f, 0f, width.toFloat(), 0f, 0f, height.toFloat())
        val dst = floatArrayOf(p0[0], p0[1], px[0], px[1], py[0], py[1])
        val viewToLayer = Matrix()
        if (!viewToLayer.setPolyToPoly(src, 0, dst, 0, 3)) { targetCanvas.drawBitmap(bitmap, 0f, 0f, paint); return }
        val mappedMask = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val mc = Canvas(mappedMask); mc.concat(viewToLayer); mc.drawBitmap(mask, 0f, 0f, null)
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val rc = Canvas(result); rc.drawBitmap(bitmap, 0f, 0f, null)
        val dstIn = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        rc.drawBitmap(mappedMask, 0f, 0f, dstIn); dstIn.xfermode = null
        targetCanvas.drawBitmap(result, 0f, 0f, paint)
        mappedMask.recycle(); result.recycle()
    }

    /** High-contrast contour around pixels whose mask alpha is at least 128. */
    private fun selectionBoundaryPath(): Path? {
        selectionBoundaryCache?.let { return it }
        val b = selectionMaskBitmap ?: return null
        if (b.width < 2 || b.height < 2) return null
        val buf = ByteBuffer.allocate(b.rowBytes * b.height); b.copyPixelsToBuffer(buf)
        val raw = buf.array(); val path = Path(); var found = false
        fun selected(x: Int, y: Int): Boolean =
            (raw[y * b.rowBytes + x].toInt() and 255) >= 128
        for (y in 0 until b.height) for (x in 0 until b.width) {
            if (!selected(x, y)) continue
            if (y == 0 || !selected(x, y - 1)) { path.moveTo(x.toFloat(), y.toFloat()); path.lineTo(x + 1f, y.toFloat()); found = true }
            if (y == b.height - 1 || !selected(x, y + 1)) { path.moveTo(x.toFloat(), y + 1f); path.lineTo(x + 1f, y + 1f); found = true }
            if (x == 0 || !selected(x - 1, y)) { path.moveTo(x.toFloat(), y.toFloat()); path.lineTo(x.toFloat(), y + 1f); found = true }
            if (x == b.width - 1 || !selected(x + 1, y)) { path.moveTo(x + 1f, y.toFloat()); path.lineTo(x + 1f, y + 1f); found = true }
        }
        return if (found) path.also { selectionBoundaryCache = it } else null
    }

// ───── MemeCanvasView.kt lines 2936-2950 ─────

        renderArtwork(
            canvas,
            includeSelectionGuides = true
        )

        if (hasActiveSelection) {
            val mask = selectionMaskBitmap
            if (selectionEditing && selectionOverlayVisible && mask != null) {
                canvas.drawBitmap(mask, 0f, 0f, selectionOverlayPaint)
            } else if (!selectionEditing) {
                selectionBoundaryPath()?.let { canvas.drawPath(it, selectionDashPaint) }
            }
        }
        drawEraserCursor(canvas)

// ───── MemeCanvasView.kt lines 3270-3300 ─────

    private fun drawEraserCursor(canvas: Canvas) {
        if (!eraserCursorVisible) return
        val smudging = tool == EditorTool.SMUDGE
        if (!smudging && (tool != EditorTool.ERASER || eraser.type == EraserType.SHAPE)) return
        val d = resources.displayMetrics.density
        val r = (if (smudging) (if (softenMode) soften.size else smudge.size) else eraser.size).coerceIn(2f, 400f) / 2f
        // Dark outline underneath keeps the thin white ring readable on light artwork.
        eraserRingPaint.color = 0x99000000.toInt()
        eraserRingPaint.strokeWidth = 2.5f * d / viewScale
        canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserRingPaint)
        eraserRingPaint.color = Color.WHITE
        eraserRingPaint.strokeWidth = 1f * d / viewScale
        canvas.drawCircle(eraserCursorX, eraserCursorY, r, eraserRingPaint)

        if (smudging && (if (softenMode) soften.hardness else smudge.hardness) < 98) {
            // Inner ring: where the smudge is at full force. Outside it the effect feathers away.
            val inner = r * ((if (softenMode) soften.hardness else smudge.hardness) / 100f)
            if (inner > 3f * d / viewScale) {
                eraserRingPaint.color = 0x66000000
                eraserRingPaint.strokeWidth = 2f * d / viewScale
                canvas.drawCircle(eraserCursorX, eraserCursorY, inner, eraserRingPaint)
                eraserRingPaint.color = 0xB3FFFFFF.toInt()
                eraserRingPaint.strokeWidth = 0.75f * d / viewScale
                canvas.drawCircle(eraserCursorX, eraserCursorY, inner, eraserRingPaint)
            }
        }
    }

    // ── Smudge ────────────────────────────────────────────────────────────────────────────────


// ───── MemeCanvasView.kt lines 3299-3440 ─────
    // ── Smudge ────────────────────────────────────────────────────────────────────────────────

    private fun handleSmudgeTouch(event: MotionEvent, x: Float, y: Float): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                endSmudgeStroke()

                var idx = activeLayerIndex
                var elem = idx?.let { elements.getOrNull(it) }

                if (elem == null || elem is CaptionItem) {
                    // Nothing pixel-based selected: pick the photo under the finger.
                    val hit = hitTestImageIndex(x, y)
                    if (hit != null) {
                        idx = hit
                        elem = elements[hit]
                    }
                }

                if (elem == null) return true
                if (elem is CaptionItem) {
                    onSmudgeUnavailable?.invoke("Smudge works on photo layers. Select a photo first.")
                    return true
                }
                if (!elem.visible || elem.locked) return true
                if (idx != activeLayerIndex) {
                    activateLayer(idx!!)
                    onLayersChanged?.invoke()
                }

                var bmp: Bitmap
                val sx: Float
                val sy: Float
                when (elem) {
                    is ImageLayer -> {
                        bmp = elem.bitmap
                        val m = imageMetrics(elem)
                        sx = (1f / m.totalScaleX).coerceAtLeast(0.05f)
                        sy = (1f / m.totalScaleY).coerceAtLeast(0.05f)
                    }
                    is PaintLayer -> {
                        bmp = elem.bitmap
                        sx = (bmp.width.toFloat() / maxOf(width, 1)).coerceAtLeast(0.05f)
                        sy = (bmp.height.toFloat() / maxOf(height, 1)).coerceAtLeast(0.05f)
                    }
                    else -> return true
                }
                if (!bmp.isMutable) return true

                val pt = mapSmudgePoint(elem, x, y) ?: return true

                // Snapshot first so the whole stroke is one undo step, then detach the
                // working pixels from the pristine imported source (copy-on-write).
                saveState()
                if (elem is ImageLayer && elem.bitmap === elem.originalBitmap) {
                    elem.bitmap = elem.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                    bmp = elem.bitmap
                }
                smudgeUndoPushed = true
                smudgeTargetIndex = idx
                val activeSelectionMask = buildSelectionMaskForLayer(idx!!, bmp)
                smudgeStroker = (
                    if (softenMode) SoftenStroker(bmp, soften, sx, sy, activeSelectionMask)
                    else SmudgeStroker(bmp, smudge, sx, sy, activeSelectionMask)
                ).also { it.begin(pt[0], pt[1]) }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val stroker = smudgeStroker ?: return true
                val elem = smudgeTargetIndex?.let { elements.getOrNull(it) } ?: return true

                for (h in 0 until event.historySize) {
                    mapSmudgePoint(elem, event.getHistoricalX(h), event.getHistoricalY(h))
                        ?.let { stroker.dragTo(it[0], it[1]) }
                }
                mapSmudgePoint(elem, x, y)?.let { stroker.dragTo(it[0], it[1]) }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                val stroker = smudgeStroker
                if (stroker != null) {
                    val elem = smudgeTargetIndex?.let { elements.getOrNull(it) }
                    if (event.actionMasked == MotionEvent.ACTION_UP && elem != null) {
                        mapSmudgePoint(elem, x, y)?.let { stroker.dragTo(it[0], it[1]) }
                    }
                    // A tap that moved nothing must not leave an empty undo step behind.
                    if (!stroker.hasChanged() && smudgeUndoPushed) history.discardLatestUndo()
                    // Smudged pixels no longer match a parametric shape, so the layer is
                    // rasterised (like Photoshop) instead of silently losing the smudge on edit.
                    if (stroker.hasChanged() && elem is ImageLayer) elem.shapeSpec = null
                    endSmudgeStroke()
                    onLayersChanged?.invoke()
                    invalidate()
                }
                return true
            }
        }
        return true
    }

    private fun endSmudgeStroke() {
        smudgeStroker = null
        smudgeTargetIndex = null
        smudgeUndoPushed = false
    }

    /** Rasterizes the independent view-space selection into the active photo/paint bitmap. */
    private fun buildSelectionMaskForLayer(index: Int, bitmap: Bitmap): ByteArray? {
        if (!hasActiveSelection) return null
        val p0 = mapSmudgePoint(elements[index], 0f, 0f) ?: return null
        val px = mapSmudgePoint(elements[index], width.toFloat(), 0f) ?: return null
        val py = mapSmudgePoint(elements[index], 0f, height.toFloat()) ?: return null
        val src = floatArrayOf(0f, 0f, width.toFloat(), 0f, 0f, height.toFloat())
        val dst = floatArrayOf(p0[0], p0[1], px[0], px[1], py[0], py[1])
        val transform = Matrix()
        if (!transform.setPolyToPoly(src, 0, dst, 0, 3)) return null
        val mask = selectionMaskBitmap ?: return null
        val mapped = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ALPHA_8)
        try {
            val mc = Canvas(mapped)
            mc.concat(transform)
            val maskPaint = Paint(Paint.FILTER_BITMAP_FLAG)
            mc.drawBitmap(mask, 0f, 0f, maskPaint)
            val bytes = ByteBuffer.allocate(mapped.rowBytes * mapped.height)
            mapped.copyPixelsToBuffer(bytes)
            val raw = bytes.array()
            val result = ByteArray(bitmap.width * bitmap.height)
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    result[y * bitmap.width + x] = raw[y * mapped.rowBytes + x]
                }
            }
            return result
        } finally {
            mapped.recycle()
        }
    }

// ───── MemeCanvasView.kt lines 3445-3465 ─────
            vx / maxOf(width, 1) * elem.bitmap.width,
            vy / maxOf(height, 1) * elem.bitmap.height
        )
        else -> null
    }

    private fun dispatchToEditor(e: MotionEvent): Boolean {
        val mapped = MotionEvent.obtain(e)
        mapped.transform(viewInverse)
        if (tool == EditorTool.ERASER || tool == EditorTool.SMUDGE) {
            when (mapped.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    eraserCursorX = mapped.x
                    eraserCursorY = mapped.y
                    eraserCursorHasPosition = true
                    eraserCursorVisible = true
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    eraserCursorVisible = false
                    invalidate()

// ───── MemeCanvasView.kt lines 3534-3570 ─────
    ): Boolean {
        val x = event.x
        val y = event.y

        if (tool == EditorTool.MAGIC_WAND) return handleMagicWandTouch(event, x, y)

        if (selectionEditing) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (tool == EditorTool.FILL) { selectionStrokeInProgress = true }
                    else {
                        saveSelectionUndo(); ensureSelectionMask()
                        selectionStrokePath = Path().apply { moveTo(x, y); lineTo(x + 0.01f, y + 0.01f) }
                        selectionStrokeInProgress = true
                    }
                    invalidate()
                }
                MotionEvent.ACTION_MOVE -> if (selectionStrokeInProgress && tool != EditorTool.FILL) {
                    selectionStrokePath?.lineTo(x, y); invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (selectionStrokeInProgress && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (tool == EditorTool.FILL) fillSelectionFromTap(x, y)
                        else selectionStrokePath?.let { applySelectionStroke(it) }
                    }
                    selectionStrokePath = null; selectionStrokeInProgress = false; invalidate()
                }
            }
            return true
        }

        if (selectionRestrictionEnabled && hasActiveSelection &&
            (tool == EditorTool.BRUSH || tool == EditorTool.ERASER || tool == EditorTool.FILL || tool == EditorTool.SMUDGE)) {
            val mask = selectionMaskBitmap
            if (mask != null && Color.alpha(mask.getPixel(x.toInt().coerceIn(0, mask.width-1), y.toInt().coerceIn(0, mask.height-1))) == 0) return true
        }

