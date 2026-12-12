# Stage 3 — Colored Pencil and Charcoal Deposition

Implemented on top of the Stage 2 Graphite Pencil project.

## Changes
- Added a dedicated `COLORED_PENCIL` brush style to the existing brush catalog and selector. It appears in the Sketch category and retains the existing brush panel workflow.
- Added `PigmentEngine.kt`, a separate tiled natural-media rasterizer for Colored Pencil and Charcoal.
- Colored Pencil uses fine paper-tooth variation, incomplete pigment coverage, narrow marks, and cumulative deposition so overlapping passes build color rather than behaving like an opaque pen.
- Charcoal uses a wider, softer powder footprint with clumped grain and irregular edge falloff. Its built-in grain replaces the old default full-stroke charcoal texture overlay; user-selected alternate texture patterns remain available.
- Both media use the Stage 1 finger speed samples and pressure samples when available. Finger movement changes deposition subtly; stylus pressure remains available through the existing input stream.
- Rendering is clipped to 192 x 192 pixel tiles to bound temporary coverage arrays for large canvases.
- Existing graphite Pencil, Soft Pencil, Sketch Pencil, and Coarse Pencil routing is unchanged.
- Existing toolbar, selector layout, layer workflow, and brush settings UI are retained.

## Files changed
- `app/src/main/java/com/memelab/editor/EditorModels.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/BrushSelectorPanel.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/tools/BrushTool.kt`
- Added `app/src/main/java/com/memelab/editor/tools/PigmentEngine.kt`

## Verification
- `PigmentEngine.kt` compiled with Kotlin compiler against minimal Android graphics API stubs (syntax/type-shape check only).
- ZIP integrity and project-root layout checked after packaging.
- Full Android Gradle build and on-device drawing/performance tests were not run in this environment. The archive does not include a Gradle wrapper and system Gradle / Android SDK are unavailable.

## Known limitation
- The active in-progress stroke still uses the existing lightweight preview path. The new colored-pencil and charcoal deposition is applied when the stroke is committed, matching the current Stage 2 committed-stroke rendering approach.
