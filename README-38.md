# Stage 38 — Direct Canvas Gradient Handles & Advanced Gradient Stops

## Implemented

- Added a **Gradient Canvas Handles** drawing action. Select an editable gradient layer and activate it to manipulate the recipe directly on the artwork; activate the action again to finish.
- Directly drag the gradient center to reposition it.
- Drag the direction handle for linear/conical gradients to change the angle.
- Drag the radial handle to change the radius.
- Linear gradients display individual stop handles; dragging a stop changes its normalized position while keeping neighboring stops ordered and separated.
- Canvas handles and the live preview follow the selected gradient layer transform matrix, so editing still aligns after moving, scaling or rotating the layer.
- Added persisted `stopPositions` to editable gradient recipes and passed them into the gradient renderer. Older projects without stop positions retain evenly spaced stops.
- The Edit Gradient Layer dialog now has Add stop / Remove last controls and retains direct HEX color editing.
- Existing recipe-based project persistence and undo checkpoints are reused when a canvas gesture is committed.

## Interaction

1. Select a saved editable Gradient layer in the layer panel.
2. Choose **Gradient Canvas Handles**.
3. Drag the center, direction/radius, or linear stop handles on the canvas.
4. Choose **Gradient Canvas Handles** again to leave the mode.
5. Use **Edit Gradient Layer** to change stop colors, add/remove stops, or edit numeric settings.

## Validation

- `ProfessionalFillEngine.kt` and `EditableGradientLayer.kt` compiled with Kotlin against lightweight Android graphics/JSON stubs.
- ZIP integrity check passed.
- Full Android Gradle build, complete activity/canvas compilation, and device interaction testing were not performed because this source bundle does not contain a complete Android project/build environment.

## Limitations

- Direct stop-position handles are currently supported for linear gradients. Radial and conical gradients have center and radius/angle controls respectively.
- The live gesture preview is rendered as a transformed canvas overlay while dragging; the saved layer is committed through the existing raster-cache layer model on pointer release. It is not a GPU shader layer.
- First and last linear stops can be repositioned to the gradient endpoints but are constrained within 0–1 and cannot cross adjacent stops.
