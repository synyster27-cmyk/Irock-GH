# Transform X / cancel button fix

- Shape Eraser's X now dismisses the pending preview and keeps it dismissed instead of recreating it on the next touch.
- Dismissal resets when leaving the Eraser tool, re-entering Shape Eraser, or switching away from the shape eraser preset.
- Applying the Shape Eraser clears the dismissal state for the next use.
- Text and image/shape transform X controls were inspected: their handlers remove the selected layer and refresh the layer list/canvas. Their touch targets remain larger than the drawn icons.

Build/device interaction testing is still required.
