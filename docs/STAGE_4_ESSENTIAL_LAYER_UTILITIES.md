# Stage 4 – Essential Layer Utilities

Implemented on top of Stage 3B:

- Reference Layer flags for raster layers and folders; flags are included in layer-tree snapshots and `.ava` serialization.
- Bucket Fill and Magic Wand sample the composite of marked reference layers/folders while edits remain on the active paint/selection target.
- Clear Layer erases the active layer without deleting it. It refuses locked or Alpha-Locked layers because clearing would violate Alpha Lock's preserved coverage.
- Invert Layer Colors changes RGB while preserving alpha.
- Flip Horizontal / Vertical changes only the active layer bitmap.
- Rasterize converts the active image/raster layer to a standard paint layer while preserving its placement, opacity, blend mode, clipping and reference flag. Text and vector-shape content in this project is already raster-backed when created.

Validation: archive integrity and XML parsing checked. A full Android Gradle build was not run because this environment has no Gradle installation or Gradle wrapper. Android runtime behavior still requires device testing.
