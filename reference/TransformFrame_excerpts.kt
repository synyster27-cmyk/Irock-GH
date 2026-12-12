// EXCERPTS: the thin frame around a photo / shape with 4 corner buttons (copied; the old app keeps them). Reference only - not compiled.
// Corners: top-left = DELETE (X), top-right = ROTATE, bottom-right = RESIZE (SCALE), bottom-left = CONFIRM (checkmark).
// Photos and shapes are ImageLayer (shapes carry a shapeSpec). Text uses the same idea via CaptionItem (not copied).
// Real file in this project: ui/TransformGuides.kt (smart guides, angle pill). See docs/TRANSFORM_CONFIRM_WORKFLOW.md, SMART_GUIDES_NOTES.md.

// ───── MemeCanvasView.kt lines 166-243 ─────
    // ── Smart guides: rotation snap, centre/edge snap lines and the angle pill (see TransformGuides) ──
    private val guides = TransformGuides(
        density = resources.displayMetrics.density,
        requestRedraw = { invalidate() },
        performHaptic = { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    )

    /** Master switch for smart guides (Layers panel toggle). Off = layers move and rotate freely. */
    var transformGuidesEnabled: Boolean
        get() = guides.enabled
        set(value) { guides.enabled = value }

    /**
     * Keep proportions (Layers panel toggle). On: dragging the corner handle of a photo, shape or text scales it evenly, so it
     * can never get fat or thin. Off: the corner handle stretches width and height independently.
     */
    var lockImageAspect: Boolean = true

    /** Screen pixels per canvas pixel under the current zoom. */
    private fun viewZoom(): Float {
        val v = FloatArray(9)
        viewMatrix.getValues(v)
        return hypot(v[0], v[3]).coerceAtLeast(0.0001f)
    }

    /** Rotated bounding box of a layer in canvas pixels, or null for layer types that have none. */
    private fun guideBox(element: CanvasElement): RectF? = when (element) {
        is ImageLayer -> imageMetrics(element).let {
            TransformGuides.rotatedBounds(it.cx, it.cy, it.drawnW, it.drawnH, element.rotationDeg)
        }
        is CaptionItem -> captionBounds(element)
        else -> null
    }

    /**
     * Single hook for every move / rotate update of a layer. Snaps its rotation ([rotating]) and its position
     * ([moving]), and keeps the angle pill attached. [startRotationDeg] is the layer's angle when the gesture began.
     */
    private fun applyTransformGuides(index: Int, rotating: Boolean, moving: Boolean, startRotationDeg: Float) {
        if (!guides.enabled || width <= 0 || height <= 0) return
        val element = elements.getOrNull(index) ?: return
        if (!guides.isGestureActive) {
            // Other layers do not move during a gesture, so snapshot their boxes once.
            val others = elements.mapIndexedNotNull { i, other ->
                if (i == index || !other.visible) null else guideBox(other)
            }
            guides.begin(width, height, viewZoom(), others)
        }
        if (rotating) {
            when (element) {
                is ImageLayer -> element.rotationDeg = guides.snapRotation(element.rotationDeg, startRotationDeg)
                is CaptionItem -> element.rotationDeg = guides.snapRotation(element.rotationDeg, startRotationDeg)
                else -> Unit
            }
        }
        val box = guideBox(element) ?: return                 // after the snapped angle: the box depends on it
        if (moving) {
            val p = guides.snapPosition(box.centerX(), box.centerY(), box.width() / 2f, box.height() / 2f)
            val xr = (p.x / width).coerceIn(0.02f, 0.98f)
            val yr = (p.y / height).coerceIn(0.02f, 0.98f)
            when (element) {
                is ImageLayer -> { element.xRatio = xr; element.yRatio = yr }
                is CaptionItem -> { element.xRatio = xr; element.yRatio = yr }
                else -> Unit
            }
            box.offset(width * xr - box.centerX(), height * yr - box.centerY())
        }
        guides.trackBounds(box)
    }

    override fun onDetachedFromWindow() {
        guides.reset()
        super.onDetachedFromWindow()
    }

    private var lastShapeTapTime = 0L
    private var lastShapeTapX = 0f
    private var lastShapeTapY = 0f

// ───── MemeCanvasView.kt lines 244-262 ─────
    private var transformEditing = false
    private var draggedCaptionIndex: Int? = null
    private var draggedImageIndex: Int? = null
    private var imageHandle: CaptionHandle = CaptionHandle.MOVE
    private var imageHandleStartDistance = 1f
    private var imageResizeStartW = 1f
    private var imageResizeStartH = 1f
    private var imageHandleStartAngle = 0f
    private var imageHandleStartScale = 1f
    private var imageHandleStartScaleX = 1f
    private var imageHandleStartScaleY = 1f
    private var imageHandleStartLocalX = 1f
    private var imageHandleStartLocalY = 1f
    private var imageHandleStartRotation = 0f
    private var imageHandleStartCenterX = 0f
    private var imageHandleStartCenterY = 0f
    // Fixed opposite corner used while independently resizing editable shape layers.
    private var imageResizeAnchorX = 0f
    private var imageResizeAnchorY = 0f

// ───── MemeCanvasView.kt (ImageMetrics) lines 1730-1765 ─────
    private fun imageMetrics(layer: ImageLayer): ImageMetrics {
        val img = layer.bitmap

        val baseScale = min(
            width.toFloat() / img.width,
            height.toFloat() / img.height
        )

        val totalScale = baseScale * layer.userScale
        val totalScaleX = totalScale * layer.userScaleX
        val totalScaleY = totalScale * layer.userScaleY
        val cx = width * layer.xRatio
        val cy = height * layer.yRatio

        return ImageMetrics(
            cx,
            cy,
            totalScale,
            totalScaleX,
            totalScaleY,
            img.width * totalScaleX,
            img.height * totalScaleY
        )
    }

    private data class ImageMetrics(
        val cx: Float,
        val cy: Float,
        val totalScale: Float,
        val totalScaleX: Float,
        val totalScaleY: Float,
        val drawnW: Float,
        val drawnH: Float
    )

    private fun viewToBitmapPoint(

// ───── MemeCanvasView.kt (frame + 4 handles drawing) lines 2641-2723 ─────
    /** Half-size of the visible content used by the selection frame and its corner handles. */
    private fun imageSelectionHalfSize(layer: ImageLayer, m: ImageMetrics): Pair<Float, Float> {
        val spec = layer.shapeSpec ?: return (m.drawnW * 0.5f) to (m.drawnH * 0.5f)
        val contentScale = (spec.sizePercent / 100f).coerceIn(0.12f, 0.92f)
        // Include a small allowance for anti-aliased edges and the shape's stroke.
        val strokeAllowance = (layer.bitmap.width * 0.009f * spec.strokeWidthPercent.coerceIn(1, 20) * m.totalScaleX) * 0.55f
        val strokeAllowanceY = (layer.bitmap.width * 0.009f * spec.strokeWidthPercent.coerceIn(1, 20) * m.totalScaleY) * 0.55f
        return (m.drawnW * contentScale * 0.5f + strokeAllowance) to
            (m.drawnH * contentScale * 0.5f + strokeAllowanceY)
    }

    private fun drawImageSelectionOutline(
        canvas: Canvas,
        layer: ImageLayer
    ) {
        val m = imageMetrics(layer)

        canvas.save()
        canvas.translate(m.cx, m.cy)
        canvas.rotate(layer.rotationDeg)

        // Match the visible artwork bounds. Shape layers are rendered onto a larger
        // transparent bitmap, so their selection frame must follow the actual shape,
        // not the transparent canvas around it. Photos still use their full image edge.
        val (halfW, halfH) = imageSelectionHalfSize(layer, m)

        paint.xfermode = null
        paint.alpha = 255
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.parseColor("#FFFFFF")

        canvas.drawRect(
            -halfW,
            -halfH,
            halfW,
            halfH,
            paint
        )

        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE

        // Three distinct corner controls: delete (top-left), rotate (top-right), resize (bottom-right).
        val handleRadius = 13f
        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 28, 30)
            style = Paint.Style.FILL
        }
        val controls = listOf(
            floatArrayOf(-halfW, -halfH),
            floatArrayOf(halfW, -halfH),
            floatArrayOf(halfW, halfH),
            floatArrayOf(-halfW, halfH)
        )
        controls.forEach { point ->
            canvas.drawCircle(point[0], point[1], handleRadius, paint)
            canvas.drawCircle(point[0], point[1], handleRadius - 2f, darkPaint)
        }

        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2.3f
            strokeCap = Paint.Cap.ROUND
        }
        // Delete X.
        canvas.drawLine(-halfW - 4.5f, -halfH - 4.5f, -halfW + 4.5f, -halfH + 4.5f, iconPaint)
        canvas.drawLine(-halfW + 4.5f, -halfH - 4.5f, -halfW - 4.5f, -halfH + 4.5f, iconPaint)
        // Rotate arrow.
        canvas.drawArc(RectF(halfW - 6f, -halfH - 6f, halfW + 6f, -halfH + 6f), 35f, 285f, false, iconPaint)
        canvas.drawLine(halfW + 4f, -halfH - 7f, halfW + 8f, -halfH - 2f, iconPaint)
        // Resize diagonal arrow.
        canvas.drawLine(halfW - 6f, halfH + 6f, halfW + 6f, halfH - 6f, iconPaint)
        canvas.drawLine(halfW + 1f, halfH - 6f, halfW + 6f, halfH - 6f, iconPaint)
        canvas.drawLine(halfW + 6f, halfH - 6f, halfW + 6f, halfH - 1f, iconPaint)
        // Confirm ✓ at bottom-left.
        canvas.drawLine(-halfW - 6f, halfH, -halfW - 1f, halfH + 5f, iconPaint)
        canvas.drawLine(-halfW - 1f, halfH + 5f, -halfW + 7f, halfH - 6f, iconPaint)

        canvas.restore()
    }


// ───── MemeCanvasView.kt (handle hit-testing) lines 2724-2745 ─────
    private fun imageHandleAt(layer: ImageLayer, x: Float, y: Float): CaptionHandle? {
        val m = imageMetrics(layer)
        val dx = x - m.cx
        val dy = y - m.cy
        val rad = Math.toRadians((-layer.rotationDeg).toDouble())
        val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
        val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()
        val (halfW, halfH) = imageSelectionHalfSize(layer, m)
        val touchRadius = 30f
        fun near(hx: Float, hy: Float) = hypot(lx - hx, ly - hy) <= touchRadius
        if (near(-halfW, -halfH)) return CaptionHandle.DELETE
        if (near(halfW, -halfH)) return CaptionHandle.ROTATE
        if (near(halfW, halfH)) return CaptionHandle.SCALE
        if (near(-halfW, halfH)) return CaptionHandle.CONFIRM
        return null
    }

    private fun captionBounds(
        caption: CaptionItem
    ): RectF =
        TextRenderer.bounds(
            caption,

// ───── MemeCanvasView.kt (touch DOWN on a photo/shape: delete, confirm, start drag) lines 3904-3977 ─────
                    return true
                }

                val touchedImage =
                    hitTestImageIndex(x, y)

                if (touchedImage != null) {
                    val shapeLayer = elements[touchedImage] as? ImageLayer
                    val isEditableShape = shapeLayer?.shapeSpec != null
                    val now = event.eventTime
                    val doubleTap = isEditableShape && now - lastShapeTapTime in 1L..350L &&
                        hypot(x - lastShapeTapX, y - lastShapeTapY) <= 32f * resources.displayMetrics.density
                    lastShapeTapTime = if (isEditableShape) now else 0L
                    lastShapeTapX = x
                    lastShapeTapY = y
                    if (doubleTap) {
                        activateLayer(touchedImage)
                        draggedImageIndex = null
                        onLayersChanged?.invoke()
                        onShapeEditRequested?.invoke(touchedImage)
                        invalidate()
                        return true
                    }
                    activateLayer(touchedImage)
                    transformEditing = true
                    val layer = elements[touchedImage] as ImageLayer
                    val handle = imageHandleAt(layer, x, y) ?: CaptionHandle.MOVE
                    if (handle == CaptionHandle.DELETE) {
                        saveState()
                        elements.removeAt(touchedImage)
                        activeLayerIndex = elements.indices.lastOrNull()
                        if (smartLayerLockingEnabled) activeLayerIndex?.let { activateLayer(it) }
                        onLayersChanged?.invoke()
                        invalidate()
                        return true
                    }

                    if (handle == CaptionHandle.CONFIRM) {
                        transformEditing = false
                        draggedImageIndex = null
                        invalidate()
                        return true
                    }
                    transformEditing = true
                    saveState()
                    draggedImageIndex = touchedImage
                    imageHandle = handle
                    imageHandleStartCenterX = width * layer.xRatio
                    imageHandleStartCenterY = height * layer.yRatio
                    imageHandleStartScale = layer.userScale
                    imageHandleStartScaleX = layer.userScaleX
                    imageHandleStartScaleY = layer.userScaleY
                    imageHandleStartRotation = layer.rotationDeg
                    val idx = imageMetrics(layer)
                    if (layer.shapeSpec != null && handle == CaptionHandle.SCALE) {
                        // Keep the top-left corner fixed in the shape's rotated coordinate space.
                        val angle = Math.toRadians(layer.rotationDeg.toDouble())
                        val c = cos(angle).toFloat()
                        val sn = sin(angle).toFloat()
                        imageResizeStartW = idx.drawnW
                        imageResizeStartH = idx.drawnH
                        imageResizeAnchorX = idx.cx - idx.drawnW * 0.5f * c + idx.drawnH * 0.5f * sn
                        imageResizeAnchorY = idx.cy - idx.drawnW * 0.5f * sn - idx.drawnH * 0.5f * c
                    }
                    val idxX = x - imageHandleStartCenterX
                    val idxY = y - imageHandleStartCenterY
                    val irad = Math.toRadians((-layer.rotationDeg).toDouble())
                    imageHandleStartLocalX = (idxX * cos(irad) - idxY * sin(irad)).toFloat().coerceAtLeast(1f)
                    imageHandleStartLocalY = (idxX * sin(irad) + idxY * cos(irad)).toFloat().coerceAtLeast(1f)
                    imageHandleStartDistance = hypot(x - imageHandleStartCenterX, y - imageHandleStartCenterY).coerceAtLeast(1f)
                    imageHandleStartAngle = Math.toDegrees(atan2((y - imageHandleStartCenterY).toDouble(), (x - imageHandleStartCenterX).toDouble())).toFloat()
                    dragOffsetX = x - imageHandleStartCenterX
                    dragOffsetY = y - imageHandleStartCenterY
                    onLayersChanged?.invoke()

// ───── MemeCanvasView.kt (touch MOVE: resize / rotate / move) lines 4195-4275 ─────
                        imgLayer.yRatio =
                            (midY / height).coerceIn(0.02f, 0.98f)
                        imgIdx?.let { applyTransformGuides(it, rotating = true, moving = true, startRotationDeg = pinchInitialRotation) }
                    } else {
                        when (imageHandle) {
                            CaptionHandle.SCALE -> {
                                if (imgLayer.shapeSpec != null) {
                                    // Convert the pointer into the shape's unrotated axes, measured
                                    // from the fixed opposite corner. Width and height are independent.
                                    val angle = Math.toRadians(imgLayer.rotationDeg.toDouble())
                                    val c = cos(angle).toFloat()
                                    val sn = sin(angle).toFloat()
                                    val dx = x - imageResizeAnchorX
                                    val dy = y - imageResizeAnchorY
                                    var desiredW = (dx * c + dy * sn).coerceIn(36f, min(width, height) * 1.5f)
                                    var desiredH = (-dx * sn + dy * c).coerceIn(36f, min(width, height) * 1.5f)
                                    if (lockImageAspect && imageResizeStartW > 1f && imageResizeStartH > 1f) {
                                        // Keep the shape's starting proportions: project the finger onto the diagonal.
                                        val sw = imageResizeStartW
                                        val sh = imageResizeStartH
                                        val maxSide = min(width, height) * 1.5f
                                        val f = ((desiredW * sw + desiredH * sh) / (sw * sw + sh * sh))
                                            .coerceIn(max(36f / sw, 36f / sh), min(maxSide / sw, maxSide / sh))
                                        desiredW = sw * f
                                        desiredH = sh * f
                                    }

                                    val baseScale = min(
                                        width.toFloat() / imgLayer.bitmap.width,
                                        height.toFloat() / imgLayer.bitmap.height
                                    ) * imgLayer.userScale
                                    if (baseScale > 0f) {
                                        imgLayer.userScaleX = (desiredW / (imgLayer.bitmap.width * baseScale)).coerceIn(0.02f, 12f)
                                        imgLayer.userScaleY = (desiredH / (imgLayer.bitmap.height * baseScale)).coerceIn(0.02f, 12f)
                                    }

                                    // Move the layer center to the midpoint; the opposite corner stays put.
                                    val centerLocalX = desiredW * 0.5f
                                    val centerLocalY = desiredH * 0.5f
                                    val centerX = imageResizeAnchorX + centerLocalX * c - centerLocalY * sn
                                    val centerY = imageResizeAnchorY + centerLocalX * sn + centerLocalY * c
                                    imgLayer.xRatio = (centerX / width).coerceIn(-2f, 3f)
                                    imgLayer.yRatio = (centerY / height).coerceIn(-2f, 3f)
                                } else {
                                    val dx = x - imageHandleStartCenterX
                                    val dy = y - imageHandleStartCenterY
                                    if (lockImageAspect) {
                                        // Even scaling: one factor from the finger's distance to the centre, applied to both
                                        // axes. A photo that is already stretched keeps its current shape (use Reset stretch).
                                        val f = hypot(dx, dy) / imageHandleStartDistance
                                        val lo = max(0.15f / imageHandleStartScaleX, 0.15f / imageHandleStartScaleY)
                                        val hi = min(6f / imageHandleStartScaleX, 6f / imageHandleStartScaleY)
                                        val k = f.coerceIn(lo, max(lo, hi))
                                        imgLayer.userScaleX = imageHandleStartScaleX * k
                                        imgLayer.userScaleY = imageHandleStartScaleY * k
                                    } else {
                                        val rad = Math.toRadians((-imgLayer.rotationDeg).toDouble())
                                        val localX = (dx * cos(rad) - dy * sin(rad)).toFloat()
                                        val localY = (dx * sin(rad) + dy * cos(rad)).toFloat()
                                        imgLayer.userScaleX = (imageHandleStartScaleX * (localX / imageHandleStartLocalX)).coerceIn(0.15f, 6f)
                                        imgLayer.userScaleY = (imageHandleStartScaleY * (localY / imageHandleStartLocalY)).coerceIn(0.15f, 6f)
                                    }
                                }
                            }
                            CaptionHandle.ROTATE -> {
                                val angle = Math.toDegrees(atan2((y - imageHandleStartCenterY).toDouble(), (x - imageHandleStartCenterX).toDouble())).toFloat()
                                imgLayer.rotationDeg = (imageHandleStartRotation + angle - imageHandleStartAngle) % 360f
                                imgIdx?.let { applyTransformGuides(it, rotating = true, moving = false, startRotationDeg = imageHandleStartRotation) }
                            }
                            CaptionHandle.MOVE -> {
                                imgLayer.xRatio = ((x - dragOffsetX) / width).coerceIn(0.02f, 0.98f)
                                imgLayer.yRatio = ((y - dragOffsetY) / height).coerceIn(0.02f, 0.98f)
                                imgIdx?.let { applyTransformGuides(it, rotating = false, moving = true, startRotationDeg = imageHandleStartRotation) }
                            }
                            CaptionHandle.DELETE -> Unit
                            CaptionHandle.CONFIRM -> Unit
                        }
                    }

                    invalidate()
                    return true

// ───── MainActivity.kt (Keep proportions + Smart guides settings) lines 111-112 ─────
        private const val PREF_SMART_GUIDES = "smart_guides"
        private const val PREF_KEEP_PROPORTIONS = "keep_proportions"

// ───── MainActivity.kt (apply saved settings) lines 476-481 ─────
            setBrushStyle(selectedBrushStyle)
            transformGuidesEnabled = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
                .getBoolean(PREF_SMART_GUIDES, true)
            lockImageAspect = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
                .getBoolean(PREF_KEEP_PROPORTIONS, true)


// ───── MainActivity.kt (smart guides button) lines 1790-1810 ─────
                val enabled = editor.toggleSmartLayerLocking()
                updateSmartLayerLockButton(enabled)
                Studio.toast(this@MainActivity, if (enabled) "Smart layer locking on" else "Smart layer locking off")
            }
            layersGuidesBtn = Studio.iconButton(
                this@MainActivity,
                R.drawable.ic_guides,
                "Smart guides on",
                36, 18, Studio.ACTIVE, true
            ) {
                val enabled = !editor.transformGuidesEnabled
                editor.transformGuidesEnabled = enabled
                getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE).edit().putBoolean(PREF_SMART_GUIDES, enabled).apply()
                updateGuidesButton(enabled)
                Studio.toast(this@MainActivity, if (enabled) "Smart guides on: snap, lines and angle badge" else "Smart guides off")
            }
            // Read the saved setting directly: the canvas may not exist yet while this panel is being built.
            updateGuidesButton(getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE).getBoolean(PREF_SMART_GUIDES, true))
            val closeBtn = Studio.iconButton(this@MainActivity, R.drawable.ic_close, "Close layers", 36, 18, Studio.MUTED_LABEL, true) {
                if (mergeMode) {
                    setMergeMode(false)

// ───── MainActivity.kt (Keep proportions chip) lines 1985-1998 ─────
            layersOpacityBox.addView(layersTiltRow)

            // Photo proportions: lock on/off + restore natural shape.
            layersProportionsBtn = Studio.chip(this@MainActivity, "Keep proportions: ON", true, 32) {
                val next = !editor.lockImageAspect
                editor.lockImageAspect = next
                getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE).edit().putBoolean(PREF_KEEP_PROPORTIONS, next).apply()
                updateProportionsButton()
                Studio.toast(this@MainActivity, if (next) "Photos resize evenly" else "Photos can be stretched")
            }
            layersResetStretchBtn = Studio.chip(this@MainActivity, "Reset stretch", false, 32) {
                if (editor.resetActiveLayerStretch()) Studio.toast(this@MainActivity, "Natural proportions restored")
            }.also { it.contentDescription = "Restore the selected layer to even proportions" }
            layersShapeRow = LinearLayout(this@MainActivity).apply {
