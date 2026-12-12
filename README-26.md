# Stage 26 — Natural Media Painting Engine

## Implemented
- Added a selectable Natural Media mode in Brush Settings: None, Watercolor, Oil Paint, and Dry Brush.
- Watercolor finishing pass adds local pigment diffusion, alpha-edge pooling/darkening, and paper-grain modulation. Wetness and pigment load are adjustable.
- Oil Paint finishing pass adds deterministic bristle breakup, pigment-body variation, and optional color pickup from the existing destination layer under the stroke.
- Dry Brush adds deterministic bristle gaps and grain-controlled coverage breakup.
- Added adjustable wetness, pigment load, paper/bristle grain, and oil color-pickup controls.
- Settings are included in custom brush preset capture/import/export and editable-project tool settings. Existing projects default to `None`, preserving the previous brush appearance.
- The pass is applied to the completed stroke before symmetry copies and final compositing. Eraser strokes bypass it.

## Technical scope and limitations
This is a procedural raster-media simulation, not a physically based pigment/fluid solver. Watercolor diffusion and pooling are approximated from the stroke alpha mask; oil color pickup samples the destination layer at matching pixels rather than maintaining a persistent wet paint reservoir. It does not yet simulate multi-layer pigment mixing, paper absorbency maps, drying over time, or brush bristle geometry driven by stylus direction. Large canvas performance should be measured on device; the processing pass currently scans the stroke bitmap to find its occupied bounds and processes that region.

## Validation
- `NaturalMediaEngine.kt` compiled successfully with Kotlin against minimal Android Bitmap/Color API stubs.
- ZIP integrity checked after packaging.
- Full Android Gradle build and physical-device performance testing were not possible because the supplied archive is a partial source snapshot without the complete Gradle project, resources, and dependencies.
