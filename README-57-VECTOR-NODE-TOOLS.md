# Stage 57 — Vector Anchor Node Operations

Built on Stage 56.

## Added
- Add Anchor Node: inserts an anchor at the midpoint of the longest straight segment in the first selected vector object on an unlocked layer.
- Delete Selected Anchor Node: removes the currently selected non-start anchor. The initial Move command is protected.
- Convert Selected Node to Smooth: converts a selected Line/Quad/Cubic endpoint into a cubic node and estimates tangent handles from neighboring anchors.
- Convert Selected Node to Corner: converts a selected Quad/Cubic endpoint to a straight Line endpoint.
- Each edit creates an undo checkpoint and refreshes the canvas.

## How to use
1. Open Vector Tools.
2. Choose Edit Vertices.
3. Tap an anchor on the selected vector object. The selected node index is retained after releasing the pointer.
4. Reopen Vector Tools and choose the desired node operation.
5. Add Anchor Node works on the longest straight segment of the first selected vector object; it does not yet split curved segments.

## Limitations
- Add Anchor currently inserts on straight Line segments only; curved-segment De Casteljau subdivision is not included.
- Smooth conversion estimates tangent handles and is not a mathematically shape-preserving conversion.
- A full interactive node toolbar and linked/mirrored handle mode remain future work.
- Gradle compilation could not be run in this environment because Gradle is not installed and the project archive does not include a Gradle wrapper.
