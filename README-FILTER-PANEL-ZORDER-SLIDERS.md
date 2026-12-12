# Filter panel: hidden behind canvas + sliders restyled
- Cause: MemeCanvasView has elevation 3dp, so it is drawn above non-elevated siblings in canvasFrame, covering the floating
  filter settings panel. Fix: the panel (and busy spinner) get elevation 16dp with outlineProvider=null (no shadow).
- Sliders now use Studio.styleSeekBar (thick blue track, large white thumb) with 42dp black round -/+ buttons, same as Transform.
- Also fixed earlier: refreshThumbBorders used `current` inside GradientDrawable.apply (resolved to Drawable.getCurrent()); now uses selectedFilterId.
Not compiled or device-tested here.

# More filters
New file StylizeFilters.kt + 11 filters in IbisFilterPanel (new tabs "Stylize" and "Color"; All now shows 19):
Emboss, Edge Outline, Vignette, Film Grain, Chromatic Shift, Glow, Motion Glitch, Pencil Sketch | Sepia, Threshold, Posterize.
Add another by adding a FilterDef(..., style = "id") line and a branch in StylizeFilters.apply.
Not compiled or device-tested here.

# Transparent PNG export fix
"Transparent PNG" in the menus used the same render as "Save as PNG", so the canvas paper colour (white) was baked in.
MemeCanvasView.renderComposite(includePaper) now skips the paper for "transparent_png". "Save as PNG" and JPG still include it.
Tip: for stickers, use Transparent PNG, and make sure the background is not on a layer (e.g. a white filled layer).

# Filter mode exit (✕) like ibis
A ✕ tab sits above the thumbnail strip (bottom-right) while no settings panel is open; tapping it cancels the filter and returns
to the editor. Choosing a filter shows the settings panel and hides ✕. Scrolling the thumbnail strip hides the settings panel
(✕ comes back; tap the selected filter again to reopen the panel without resetting). System Back also cancels. ✓ in the panel applies.
