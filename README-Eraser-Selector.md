# Eraser popup: ibis-style selector

- `EraserSelectorPanel` (in BrushSelectorPanel.kt) replaces the View-based eraser panel in the Compose popover.
- Preview card, four eraser types (Hard/Soft x Round/Square), ">" detail page (Edge hardness slider, Round/Square tip), pinned Thickness/Opacity.
- Thickness/Opacity use the existing shared callbacks; hardness and shape go through `EraserAccess` to the canvas and `BrushEraserState`.
