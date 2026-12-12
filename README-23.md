# AVA Stage 23D — Editable Animation Frames

This continuation builds on Stage 23C (timeline, per-frame timing, GIF and MP4 export). It adds an in-session bridge between the animation timeline and the existing layered canvas editor.

## Added in Stage 23D

### Editable captured frames
- Capturing a frame now stores both its rendered thumbnail/export bitmap and a deep snapshot of the editable document.
- The document snapshot retains raster paint layers, image layers, layer properties, layer-folder hierarchy and masks, plus vector layers and vector objects.
- Snapshot pixels and folder masks are copied; animation frames do not share mutable artwork bitmaps with the live canvas.
- Duplicating a layered frame creates an independent copy of its editable document snapshot.
- Deleting frames and clearing/replacing the timeline release owned frame bitmaps and layer snapshots.
- A separate document-memory budget (96 MiB) limits retained per-frame layer snapshots in addition to the existing 48 MiB rendered-frame budget.

### Edit / update workflow
1. Open Animation Timeline and select a frame.
2. Tap **Edit Frame**. Captured frames load their full raster/image/vector layer stack into the main editor. Imported still-image frames load as one editable raster layer.
3. Use the normal editor tools, layers, selections, vectors, brushes and erasers.
4. Reopen Animation Timeline and select the same frame.
5. Tap **Update Frame** to replace its rendered image and editable document snapshot.

The frame's playback duration and timeline position are retained when it is updated.

### Compatibility and limitations
- `.avaanim` version 1 continues to store rendered PNG frames and per-frame durations. It does **not** yet persist the editable layer snapshots. The workspace explains this and asks for confirmation before saving a flattened `.avaanim` copy, so users do not mistake it for a layered animation-project backup.
- Editable snapshots are currently in-memory for the active app session. They are released when the timeline is cleared or the activity is destroyed.
- Imported still images have no original layer metadata and therefore become a single raster layer when edited.
- Frame-level undo history is not separately stored. Editing a loaded frame uses the normal canvas undo/redo history; updating a frame replaces the timeline's stored frame snapshot.
- Onion skin remains in the timeline preview pane, not directly over the live drawing canvas.
- Audio, multiple tracks, keyframes and tweening remain out of scope.

## Integration files

Replace:
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/AnimationTimeline.kt`

Other source files are carried forward from Stage 23C for continuity. The project archive remains a partial source snapshot and does not include Gradle wrapper/build files, manifest/resources or all supporting classes.

## Device test checklist

1. Capture a frame containing multiple raster layers and a vector object.
2. Confirm the frame tile indicates layered content (`L`).
3. Edit the frame and verify the layer panel contains the original layers/folders and vector objects.
4. Change a brush stroke, text/vector object or layer visibility; update the frame.
5. Reopen Edit Frame and verify the change persisted in the timeline frame.
6. Duplicate a layered frame, edit one copy and verify the other copy remains unchanged.
7. Delete a layered frame and verify the app remains stable.
8. Import a still image, edit it and verify it loads as one raster layer (`R`).
9. Verify frame duration, order, GIF export and MP4 export remain unchanged after updating a frame.
10. Exercise the 96 MiB layer-snapshot budget and confirm a rejected capture/update reports a clear message without losing the existing frame.
11. Save `.avaanim`, reopen it and confirm the rendered frames/timing remain intact; note that layer stacks are not persisted by v1.

## Verification status

- Source-level integration and ownership paths reviewed.
- Full Android Gradle build and physical-device interaction tests have not been run because the supplied source archive is incomplete.
- Treat this as an integration candidate, not a production release.

---

## Stage 23E continuation

See `README-23E.md` for the live onion-skin canvas overlay and frame-version undo/redo additions. Stage 23E extends the Stage 23D in-session editable-frame workflow; it does not change the `.avaanim` v1 flattened-frame persistence limitation.

## Stage 23F continuation

Stage 23F upgrades `.avaanim` to version 2 and persists each frame's editable AVA layer document alongside the rendered frame and timing. Version 1 flattened projects remain readable. See `README-23F.md` for the exact persistence behavior, compatibility notes, integration files, and device test checklist.

## Stage 23G

Stage 23G adds editable animation audio clips (up to four tracks), import, clip offset/trim/volume/mute controls, and `.avaanim` v3 media persistence. See `README-23G.md` for scope and limitations. MP4 export remains video-only in this stage.
