# Stage 17E — Transform & Material Integration

## Implemented

### Canvas transform → Compose rotation HUD
- Connected the canvas' native raster/image-layer transform gesture to `CanvasEditorBridge`.
- Rotation drag publishes an absolute layer angle and active-gesture state.
- `EditorViewModel` normalizes angles to `[-180°, 180°]` and applies the configured 2° cardinal snap before returning the angle to the canvas engine.
- The canvas applies the snapped angle to the actual layer matrix, so the HUD and rendered layer stay aligned.
- Rotation gesture end clears `isRotatingTransform`; the badge therefore appears only while rotating.
- Selecting Transform activates the canvas transform frame; leaving Transform confirms the current transform.
- Selecting another layer while Transform is active refreshes the transform frame and angle.

### Transform properties controls
- The Transform tool's properties popover now has a live rotation slider, Reset 0°, and cardinal-snap toggle.
- Slider edits update the active layer matrix, not only Compose state.
- Rotation-slider edits create one undo checkpoint and publish history when the slider interaction finishes.

### Material placement
- Compose Material Browser now lists the actual built-in `MaterialPreset` values.
- Selecting a preset creates a live canvas preview.
- Scale, rotation, and opacity controls update the preview as they change.
- Rotation uses the same normalization/snap state and the floating rotation HUD.
- Reset 0° updates both state and the preview.
- Confirm commits the procedural material as a new raster layer in one undoable operation; Cancel discards the preview.
- Import Image from Device now enters the same placement flow. Imported photos remain editable `ImageLayer` objects after confirmation, preserving their source bitmap and transform.
- Preview scale/rotation/opacity are applied to the preview and carried into the committed layer.

### Canvas clipping correction
- Layer rendering is clipped to document bounds at the canvas level.
- Removed the old bitmap-dimension clip from the shared layer bitmap renderer. This prevents imported photos positioned away from the document origin from being incorrectly cropped.

## Files changed
- `EditorComposeShell.kt`
- `CanvasEditorBridge.kt`
- `MainActivity.kt`
- `MemeCanvasView.kt`
- `CanvasElements.kt`

## Verification
- ZIP integrity is checked during packaging.
- Kotlin parser screening was run on changed source files. No parser errors were reported.
- A full Gradle/Android build and physical-device interaction test were not run in this environment; Android SDK/Gradle build tooling was unavailable.

## Notes
- Procedural material preview uses a downscaled preview bitmap (maximum side 1200 px); Confirm regenerates at document resolution before committing.
- Imported photos retain their original bitmap resolution as an `ImageLayer`.
