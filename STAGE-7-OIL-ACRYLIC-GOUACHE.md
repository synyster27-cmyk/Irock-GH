# Stage 7 — Oil, Acrylic & Gouache Engine

Built from the Stage 6 Ink & Pen project.

## Changes
- Added `PaintMediaEngine`, a streamed paint-deposition renderer that draws short overlapping dabs and bristle tracks directly to the stroke canvas. It does not allocate a full-canvas bitmap or large per-pixel work buffer.
- Connected Oil Paint, Acrylic, Gouache, Flat Brush, and Dry Brush to distinct paint profiles.
- Oil Paint uses a longer, bristled deposit with visible parallel bristle tracks.
- Acrylic uses denser, more opaque coverage with a tighter bristle pattern.
- Gouache uses a more opaque, compact deposit with a restrained irregular edge.
- Flat Brush uses a broad, direction-aligned rectangular nib.
- Dry Brush uses intentionally broken bristle tracks and lower coverage.
- Added Acrylic and Gouache to the existing brush style enum, selector labels, and Paint category mapping.
- Kept the existing brush selector and settings workflow; no new toolbar controls were added.
- Finger input uses the existing speed samples as a pressure surrogate; stylus input can use captured pressure.

## Verification
- `PaintMediaEngine.kt` passed a Kotlin compiler syntax/type-shape check against minimal Android graphics stubs.
- ZIP integrity checked after packaging.
- A full Android Gradle build and physical-device drawing/performance test were not run. Do not treat the stub check as a complete app build.
