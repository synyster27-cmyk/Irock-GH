# Stage 53 — ibisPaint-inspired Ruler UI

Updated from the Stage 52 MemeLab source ZIP.

## UI changes
- Replaced the previous four-column text grid with a compact floating dark-gray ruler panel.
- Added a black Ruler control strip with OFF, Straight, Circular, Elliptical, and Radial choices.
- Added a separate-looking Symmetry Ruler strip with OFF, Mirror, Kaleidoscope, and Array choices.
- Added Ruler Color and Symmetry Ruler color rows with red/blue default swatches and a tap-to-select color list.
- Kept the existing ruler state, guide overlay, brush snapping, mirror, kaleidoscope, and array code paths.
- Applied the selected ruler/symmetry color to the guide overlay.

## Important implementation note
The existing engine stores one `activeRuler` mode, so the two visual strips select from the same active mode rather than running a geometric ruler and symmetry mode simultaneously. This preserves the existing engine behavior without introducing an unverified second ruler pipeline.

## Build status
Not compiled in this environment because Gradle is not installed. Run the repository's GitHub Actions Android build to verify compilation.
