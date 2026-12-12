# AVA Stage 23E — Live Onion Skin & Frame-Version Undo/Redo

This continuation builds on Stage 23D. It adds live neighboring-frame ghosts to the normal drawing canvas and bounded undo/redo for timeline frame updates.

## Added in Stage 23E

### Live onion skin on the drawing canvas
- Previous frames render as pink/red ghosts and following frames render as cyan ghosts.
- Previous and next directions can be enabled independently.
- The user can display 1–3 neighboring frames on each side.
- Onion opacity is adjustable from 5% to 80%.
- Ghosts are rendered in document space inside the same rotated/zoomed viewport as the artwork.
- The normal canvas tools remain active; onion images are borrowed from the timeline and are not editable layers.
- Timeline selection/playback refreshes the live ghost references. Clearing/replacing the timeline and activity destruction clear borrowed references before owned frame bitmaps are released.

### Frame-version undo/redo
- Every successful **Update Frame** records the previous rendered frame and a deep copy of its editable document snapshot.
- **Undo Frame Update** and **Redo Frame Update** restore the previous/next saved timeline version for the selected frame.
- Playback duration is restored with each saved version.
- Each frame keeps up to three undo and three redo versions.
- A shared 48 MiB history budget prunes older saved versions to limit memory use.
- Replacing a frame clears its redo branch. Deleting/clearing frames disposes their history bitmaps and document snapshots.
- Existing canvas Undo/Redo remains the detailed stroke/layer-edit history while the frame is open in the editor. The new timeline controls undo/redo completed **Update Frame** versions; they are not a second per-stroke history stack.

## Workflow
1. Open Animation Timeline and capture at least two frames.
2. Enable **Live onion skin on drawing canvas**.
3. Choose whether to show previous frames, next frames, or both.
4. Set the number of neighboring frames (1–3) and opacity.
5. Select a frame and tap **Edit Frame**. The live ghosts remain visible over the normal canvas while drawing.
6. Use the regular canvas tools and the regular canvas Undo/Redo while editing.
7. Reopen Animation Timeline and tap **Update Frame** to save the edited frame version.
8. Use **Undo Frame Update** or **Redo Frame Update** to move between saved timeline versions of that frame.

## Compatibility and limitations
- Onion-skin preferences are session settings and are not serialized into `.avaanim`.
- Onion skin is a visual guide only; it is not included in frame captures, GIF exports, or MP4 exports.
- Timeline frames remain flattened for playback/export. Stage 23D editable layer snapshots remain in-memory for the active session and are not persisted by `.avaanim` version 1.
- Frame-version history is also in-memory and is released when a frame is deleted, the timeline is replaced/cleared, or the activity is destroyed.
- The frame-version history records successful **Update Frame** operations. For individual brush strokes and layer operations, use the existing canvas Undo/Redo before updating the frame.
- Audio, multiple tracks, keyframes and tweening remain out of scope.

## Integration files

Replace:
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/AnimationTimeline.kt`

Other source files are carried forward from Stage 23D for continuity. The archive remains a partial source snapshot and does not include Gradle wrapper/build files, manifest/resources or all supporting classes.

## Verification performed

- `AnimationTimeline.kt` compiled with Kotlin/JVM against lightweight Android graphics and document-snapshot test stubs.
- Frame update history smoke test passed: update, undo, redo, bounded history, and clear/disposal paths.
- Existing timeline smoke test passed against the updated timeline source.
- ZIP integrity check passed.
- A complete Android Gradle build and physical-device rendering/gesture tests were not possible with the partial source archive and are still required.

## Device test checklist

1. Capture at least three frames with visibly different poses.
2. Enable live onion skin and confirm previous ghosts are pink/red and next ghosts are cyan.
3. Toggle previous and next independently.
4. Test 1, 2 and 3 frames per side and opacity changes.
5. Zoom and rotate the canvas; confirm onion ghosts remain aligned with artwork.
6. Draw with brushes, eraser, selection and vector tools while ghosts are visible; confirm ghosts are not modified.
7. Update a frame, undo the frame update, then redo it; confirm both rendered image and editable layers are restored.
8. Confirm frame duration remains correct through undo/redo.
9. Delete frames and open another `.avaanim`; confirm there are no stale ghost references or crashes.
10. Export GIF and MP4; confirm onion overlays are not baked into the exports.
11. Exercise the 48 MiB history budget and confirm old versions are pruned without losing the current frame.
