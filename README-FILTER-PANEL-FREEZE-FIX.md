# Filter panel freeze fix

Cause: Image Filters ran every blur on the UI thread (once per slider tick / filter choice, and the full-resolution
Apply), and BitmapBlurFilters.sample() allocated an IntArray per pixel sample, so the app stalled.

Fix:
- MainActivity.showBlurFilters(): preview and Apply now run on a background thread, 120 ms debounce, newest request wins,
  spinner while working, Apply button disabled while applying, bitmaps freed only after in-flight work finishes.
- BitmapBlurFilters.sample(): unrolled bilinear sampling, no per-sample allocation.

# ibis Paint X-style Filter panel

New file: IbisFilterPanel.kt. Tool Select > Filter (and the Filter tile / "Open Image Filters" button) now opens Filter mode:
- Bottom dock: thumbnail strip (each thumbnail is the filter applied to your layer) + tabs: All / History / Blur / Effect / Sharpen.
- Floating slider panel over the canvas appears only after you pick a filter; each slider has - / + buttons.
  Right column: check = apply, refresh = reset, chevron = collapse.
- Live preview on the layer. Back button cancels and restores the layer. Apply = one undo step.
- Moving Blur has Strength + Direction (new angle support in BitmapBlurFilters).
- Blur filters now use all CPU cores.
Touched: MainActivity.kt, EditorComposeShell.kt (isFilterMode), MemeCanvasView.kt (preview hooks), BitmapBlurFilters.kt.

# Faster slider preview
- While a slider is dragged, a low-resolution draft (long side 420 px) is rendered and stretched over the layer; the
  full-quality render runs when the slider is released (or for +/-, reset, picking a filter).
- Superseded renders are cancelled mid-calculation (BitmapBlurFilters.apply has isCancelled + scale parameters).
