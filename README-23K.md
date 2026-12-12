# AVA Stage 23K — Advanced Motion Editor

Stage 23K upgrades the Stage 23I/23J keyframe workflow into a visual motion-editing workspace.

## Included

- **Multi-layer keyframe lanes:** a timeline lane for each animated layer, with time ruler and per-layer keyframe markers.
- **Direct retiming:** drag keyframe diamonds horizontally to change their timestamps; the model re-sorts the track and prevents timestamp collisions through its existing move operation.
- **Keyframe property editor:** edit X/Y, independent scale X/Y, rotation, opacity and easing for the selected key.
- **Visual custom easing curve:** cubic timing curve with two draggable handles. The selected keyframe stores the resulting custom curve values.
- **Visual Bézier motion path editor:** drag the two control points to reshape the path between the selected key and its next key.
- **Device-local custom preset library:** save a layer's keyframe track under a name, apply it to the selected layer at the current playhead, and delete saved presets. Presets persist in app SharedPreferences and do not alter the `.avaanim` archive format.
- **Timeline integration:** a new `Advanced Motion Editor` action appears beside `Layer Keyframes` and `Motion Presets`.
- **Compatibility:** uses the existing Stage 23I keyframe model, Stage 23J preset engine, and `.avaanim` v4 persistence; no project format bump is required.

## Files added / replaced

Add:
- `app/src/main/java/com/memelab/editor/AnimationMotionEditorView.kt`
- `app/src/main/java/com/memelab/editor/AnimationCurveEditors.kt`
- `app/src/main/java/com/memelab/editor/AnimationMotionPresetLibrary.kt`

Replace:
- `app/src/main/java/com/memelab/editor/MainActivity.kt`

The archive carries forward the Stage 23J source patch, including the Stage 23H/23I/23J files.

## Interaction

1. Open the Animation Timeline and select a layer with animation keyframes.
2. Tap `Advanced Motion Editor`.
3. Drag a diamond to retime it, or tap it to edit its transform and curve.
4. In the keyframe editor, choose `CUSTOM` easing to use the draggable timing curve. Enable the cubic motion path and drag its orange handles to reshape the path.
5. Use `Save preset` to store the selected layer's keyframe track locally. `My presets` applies or deletes saved recipes.

## Verification and limitations

- Archive integrity is checked after packaging.
- The new visual timeline and curve-editor Kotlin views compiled against lightweight Android graphics/view stubs; ZIP integrity passed. Source-level review confirms the integration uses the existing `AnimationKeyframeTracks` API and animation timeline clock.
- A full Android Gradle build and on-device gesture, persistence, preview and export tests are **not** claimed: the supplied patch archive does not include the Android Gradle wrapper/build files, manifest, resources or all project dependencies.
- The visual timeline currently lays out the complete animation duration in the available dialog width; horizontal zoom/scroll, multi-select, marquee selection, snapping and undo/redo for editor gestures are not included in this stage.
- Custom presets are device-local SharedPreferences entries, not cloud-synced or exported with `.avaanim` projects.
