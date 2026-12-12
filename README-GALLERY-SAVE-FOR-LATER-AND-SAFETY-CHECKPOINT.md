# Gallery Save for Later + Per-Project Safety Checkpoints

## What changed

- Added **Save for Later** to the editor menu when editing a Gallery project. It waits for queued brush work, writes the editable `.ava` project and thumbnail through the existing Gallery save path, clears the matching safety checkpoint only after the Gallery save succeeds, and returns to Gallery.
- Enabled debounced recovery checkpoints for Gallery projects as well as non-Gallery documents. Each Gallery project now has its own `files/gallery_recovery/<project-id>/` directory, so checkpoints cannot overwrite another artwork's recovery data.
- Reduced the checkpoint debounce interval to 900 ms after committed document-history changes.
- On Gallery Edit, a checkpoint is silently loaded only when its completion timestamp is newer than the saved `.ava` file. The recovered document remains editable and is promoted to Gallery on the next successful Gallery save.
- If the normal Gallery save fails while the app is pausing, the latest available document snapshot is flushed to the per-project checkpoint.
- Project saves and recovery snapshots wait for queued brush-worker operations to finish before reading layer pixels.
- Successful Gallery saves wait for an in-flight checkpoint writer before deleting its files, preventing an older worker from recreating a stale checkpoint after the Gallery save.

## Preserved

- Existing `.ava` serialization and individual editable layers.
- Existing Gallery New/Edit workflow and thumbnail generation.
- Previous mutable-bitmap, render-buffer, mask-restoration, and missing-layer reopening fixes.
- Gallery remains the primary project manager; no recovery/discard popup was reintroduced.

## Verification

Source-level checks were performed on the modified Kotlin paths. This environment does not contain a Gradle wrapper or system Gradle installation, so Android compilation and device-level crash/force-stop/power-loss testing were not performed. A checkpoint protects the latest completed checkpoint; changes made during the debounce/write window cannot be guaranteed after immediate power loss.
