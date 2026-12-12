# Stage 42 — More Blend Modes

Implemented eight additional layer blend modes:

- Color Dodge
- Color Burn
- Soft Light
- Hard Light
- Difference
- Hue
- Color
- Luminosity

## Android compatibility

- The app minimum SDK remains 23 (Android 6.0).
- The new modes use Android's `BlendMode` compositing API, available from Android 10 (API 29).
- The API-29 calls are isolated behind an SDK-version check.
- The blend-mode picker, Compose layer menu, and compact layer-window picker expose the new modes only on Android 10+.
- Existing projects containing one of the new mode values remain readable on Android 6–9; those modes render as Normal there.
- Existing Porter-Duff modes continue to use the previous rendering path.

## Integration

The shared layer blend-mode application is used by raster/image layer drawing, layer-tree compositing, clipped-layer compositing, and merge compositing. The existing project serialization stores the enum name, so no project-format migration is required.

## Validation

Source-level integration completed. A Gradle build could not be run in this environment because the project does not include a Gradle wrapper and Gradle is not installed.
