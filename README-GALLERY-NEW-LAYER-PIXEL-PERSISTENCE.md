# Gallery new-layer pixel persistence fix

## Root cause

The layer bitmap was being modified by the brush commit and the `.ava` serializer already serializes every raster layer bitmap by index. The missing link was document-dirty notification: `addPaintLayer()` / `addPaintLayerAbove()` checkpointed the structure but did not publish the history state, and `commitBrushStroke()` relied on the pixel-delta history path to publish a change. That pixel-delta path can return without publishing when its pre-stroke backup could not be allocated (the documented low-memory fallback). In that case the brush still paints into the live bitmap, but `MainActivity` never receives `onHistoryChanged`, `hasUnsavedChanges` remains false, and `saveGalleryProject()` skips the `.ava` write because its existing unchanged-project guard returns early. The same skip leaves the Gallery thumbnail stale.

## Changes

- `MemeCanvasView.kt`: publish history/document state after creating a raster layer, after committing a brush stroke (including the low-memory/no-pixel-delta fallback), and after creating a layer above another layer.
- No changes to `AvaProjectIO`, `LayerTreeRenderer`, `GalleryStore`, `GalleryActivity`, `.ava` format, or the previous reopening fixes.

## Persistence path after fix

Layer creation / brush commit -> `publishHistoryState()` -> `MainActivity.onHistoryChanged` marks `hasUnsavedChanges = true` and schedules recovery autosave -> leaving editor invokes existing `saveGalleryProject()` -> existing `AvaProjectIO.save()` serializes each layer bitmap to `layers/<index>.png` and tree leaf indexes -> existing `renderComposite()` generates the thumbnail source -> `GalleryStore.finishSave()` writes the thumbnail. Existing Edit reopening reads the same `.ava` and restores each layer bitmap.

## Verification

- Source-path inspection completed for layer creation, brush commit, history notification, Gallery autosave, `.ava` serialization, thumbnail composition/write, and `.ava` loading.
- Confirmed the archive has project files at its root (no extra wrapper directory).
- Android build and device tests were not run: this archive has no `gradlew` wrapper and the environment has no system `gradle` command / Android build toolchain. A GitHub Actions build and device verification are still required.
