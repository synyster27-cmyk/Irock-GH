# Stage 24 — Advanced Brush Library & Preset Portability

## Implemented

- Added a visible per-brush sample stroke in the brush library. The sample varies by brush family (soft/airbrush, textured, dotted/particle, calligraphy, neon, marker and standard ink styles) and reads the saved size/opacity profile where available.
- Added **Export preset** using Android's document picker. Exports the selected built-in brush style plus its full saved settings as a versioned `ava-brush-preset` JSON file.
- Added **Export pack** for the user's custom brush collection as a versioned `ava-brush-pack` JSON file.
- Added **Import preset / pack**. Imports one preset or a pack into My Brushes, validates the format/version and brush style, limits file size and collection size, and clamps numeric settings before applying/saving.
- Imported presets become editable/manageable custom brushes and the first imported brush is selected immediately.
- Existing per-style profiles, favorites, custom brush management and brush engine settings are preserved.

## File formats

Single preset: `format = ava-brush-preset`, `version = 1`, with `baseStyle` and `settings`.

Pack: `format = ava-brush-pack`, `version = 1`, with a `presets` array containing custom brush records.

## Limitations / validation

- Brush library thumbnails are illustrative Canvas previews, not a render of the complete production brush pipeline. Some dynamics, texture masks, input pressure, and device-specific stylus behavior cannot be represented in a static thumbnail.
- This archive is a partial source patch and does not contain the full Gradle project or all imported `tools` source dependencies. A full Android Gradle build and on-device UI test cannot be run from this archive alone.
- Import/export is implemented with Android's Storage Access Framework so the user chooses where presets and packs are stored.
