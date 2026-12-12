# Select Opacity memory fix

`MemeCanvasView.selectOpaquePixelsFromActiveLayer()` now processes the active layer one row at a time instead of allocating two full-canvas `IntArray` buffers. It maps source pixels to the current selection-mask dimensions, checks for visible pixels before changing the current selection, and only then saves the selection undo state and writes the mask row by row.

`refreshSelectionState()` also scans the mask row by row rather than allocating a full-mask `ByteBuffer` just to determine whether any selection pixels exist.

The Selection Area action remains an in-editor operation. No gallery navigation was added. The change reduces temporary memory use; it does not guarantee that every unrelated crash or navigation issue is fixed.
