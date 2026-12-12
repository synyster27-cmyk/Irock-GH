# Fix: strokes jumped to another place after Transform

Cause: Transform (Translate Scale / Perspective / gesture / advanced) only stored a matrix on the layer (`layer.transform`).
Brush, eraser, fill, etc. write straight into the layer bitmap in canvas coordinates and ignore that matrix, while the layer
is displayed through it. So every new stroke was drawn at the touched spot in the bitmap, then shown displaced by the
leftover matrix (and landed in the wrong place relative to the finger).

Fix: `MemeCanvasView.bakeLayerTransform()` renders the matrix into the paint layer's pixels and resets it to identity when a
transform is confirmed (`confirmPanelTransform`, `confirmPerspectiveTransform`, `confirmGestureTransform`,
`confirmAdvancedTransform`). The picture looks the same, but the bitmap is in canvas coordinates again.
Undo still restores the previous pixels + matrix (checkpoint is taken when the transform starts).
Note: content moved outside the canvas is cropped once confirmed. Image/text layers keep their matrix.

# Transform panel: classic ibis look
IbisTransformPanel restyled to match ibis Paint X: larger tab icons/labels, "Operation" row (magnifier = fit view,
rotate arrow = reset Translation/Scale/Angle), 18-20sp labels, 16sp values, thick 7dp blue sliders (Studio.styleSeekBar)
with 42dp black round -/+ buttons, large Repeat switch, white Interpolation dropdown and Target segmented control,
vector check / close icons. The panel dock is a little taller (36%, max 300dp) and scrolls.
Not compiled or device-tested here.
