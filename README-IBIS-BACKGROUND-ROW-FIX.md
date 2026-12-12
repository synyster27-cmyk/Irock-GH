# Background row and safe drawing target

- Replaced the decorative Background symbols in the native Layer panel with working controls: canvas background color chooser, light transparency checker, dark transparency checker, and restore/show backing layer.
- Selecting the bottom raster layer named `Background` and starting Brush, Fill, Smudge, or Soften now redirects the operation to an existing unlocked paint layer immediately above it, or creates a new paint layer above Background. This avoids placing new marks beneath upper opaque layers and gives a visible explanation.
- Existing layer contents and ordering are preserved; the change does not rename or delete the existing Background raster.

Note: this is a compatibility-oriented first pass. The legacy Background raster remains in the document stack for existing project compatibility; the controls use the existing `paperMode`/visibility behavior and the existing canvas-background chooser.
