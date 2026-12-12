# Text layer visibility, placement, and editing fix

## Changes
- Text creation now renders at the document's pixel dimensions rather than the view's measured dimensions.
- Text is rasterized into a tightly bounded transparent bitmap and stored as an `ImageLayer` centered in document coordinates. Its bounds are therefore the actual text object bounds, so the existing Transform gesture can move, resize, and rotate the text independently.
- Text layers are explicitly inserted into the hierarchical `LayerTree` and then installed, so the tree renderer and flat layer list reference the same layer object.
- Generic image-layer insertion paths used for imported photos now also register their layers in the tree.
- Text content and style settings are stored as optional `textData` metadata in the `.ava` project JSON. Existing project files remain compatible because the field is optional.
- The layer context menu now offers **Edit Text** for text layers. It reopens the text editor with the saved wording and style; applying updates the existing layer instead of creating another one, while retaining its current position/transform.
- Undo snapshots and duplicated text layers preserve their text metadata.

## Files modified
- `app/src/main/java/com/memelab/editor/CanvasElements.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/AvaProjectIO.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`

## Verification
- Source-level inspection performed.
- Build not run in this environment: this ZIP does not contain `gradlew`, and no system Gradle installation is available here.
- Device tests still required: create text, move/resize it with Layer > Transform > Start gesture, edit it from the layer context menu, save/reopen through Gallery, and confirm it remains editable and independently positioned.
