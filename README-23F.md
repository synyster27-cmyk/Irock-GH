# AVA Stage 23F — Persistent Layered Animation Projects

Stage 23F extends the Stage 23E animation timeline so `.avaanim` projects can preserve editable frame documents, not only flattened playback images.

## Added in Stage 23F

### `.avaanim` format version 2
- Saves each timeline frame's rendered PNG and individual playback duration as before.
- When a frame has an editable document snapshot, also saves a native AVA editable-project archive for that frame.
- Each frame document preserves its raster paint layers, image layers and transforms, layer properties, layer-folder hierarchy, folder/layer masks, and vector layers/objects using the existing native `AvaProjectIO` serializer.
- Frame order, FPS, source canvas dimensions, and per-frame duration remain in the animation manifest.
- Frames imported as still images and not yet edited remain flattened in the project; after using **Edit Frame** and **Update Frame**, they acquire a normal editable raster-layer document and will be persisted as such.
- Saving a layered animation no longer asks the user to save a flattened-only copy. The save confirmation explains which frames have editable layer data.

### Backward compatibility and safe loading
- Version 1 `.avaanim` files remain supported and load as flattened frames.
- Version 2 files restore each available editable frame document into an independent in-memory snapshot.
- Loading builds and validates all frame images/documents before replacing the currently open timeline.
- The timeline enforces its existing 48 MiB rendered-frame budget and 96 MiB editable-document budget when accepting a loaded project.
- Archive entry names are restricted to the expected manifest, frame PNGs and frame AVA documents; duplicate, unexpected, missing, unreferenced and oversized entries are rejected.
- Temporary per-frame AVA files are deleted after save/load.

### Session and history behavior
- Editable layer stacks now survive closing and reopening the `.avaanim` project.
- Stage 23E frame-version undo/redo history is not serialized; it starts fresh after reopening.
- Onion-skin preferences remain session settings and are not serialized.
- The current active editor document is not changed while the animation's frame documents are saved or loaded.

## Workflow
1. Capture a frame from the normal canvas, or import still images into the timeline.
2. Use **Edit Frame** and **Update Frame** to create/update editable frame documents.
3. Open Animation Timeline and choose **Save .avaanim**.
4. The v2 project stores the rendered frames, durations, and any editable frame documents.
5. Reopen the `.avaanim` file. Select a frame and use **Edit Frame** to restore its full editable layer stack.
6. Edit with the normal canvas tools and update the frame as before.

## Integration files

Replace these files in the complete Android Studio project:
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/AnimationTimeline.kt`
- `app/src/main/java/com/memelab/editor/AnimationProjectIO.kt`

The archive also carries forward the other Stage 23E source files and stage READMEs. It remains a partial source snapshot and does not include Gradle wrapper/build files, manifest/resources, or all supporting classes.

## Verification performed

- `AnimationTimeline.kt` compiled against lightweight Android graphics/document-snapshot stubs.
- Existing Stage 23E frame-update undo/redo smoke test passed.
- Editable-document ownership/timing persistence smoke test passed, including rejection when the editable-document memory budget is exceeded.
- `AnimationProjectIO.kt` compiled against lightweight Android graphics, JSON, and canvas serializer stubs.
- ZIP integrity check passed.
- Full Android Gradle build, native `AvaProjectIO` round-trip, and physical-device integration were not possible with this partial source snapshot and remain required.

## Device test checklist

1. Capture at least two frames with multiple raster/image layers, folders, masks and vector objects.
2. Capture another frame, then import a still image frame.
3. Edit the imported still and tap **Update Frame** so it becomes an editable raster-layer frame.
4. Save the animation as `.avaanim`.
5. Close/reopen the project and confirm frame order, FPS and individual durations.
6. Edit each frame and confirm the layer names, visibility, opacity, image transforms, folders, masks and vector objects are restored.
7. Change one frame, update it, and confirm other frames remain unchanged.
8. Export GIF and MP4 and confirm the rendered animation remains correct.
9. Open a Stage 23-era v1 `.avaanim` and confirm it still loads as flattened frames.
10. Test a corrupt/missing frame document and confirm the currently open timeline is not replaced.
11. Reopen a project after force-closing the app and confirm editable layers persist.
12. Confirm frame-level undo/redo history starts empty after reopening (expected; it is session-only).
