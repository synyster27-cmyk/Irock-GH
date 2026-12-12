# AVA Stage 31 — Interactive Color Workflow

Stage 31 builds on Stage 30's color library and adds an interactive color wheel plus project-level palette persistence and palette management.

## Implemented

- **Interactive hue/saturation wheel** (`ColorWheelView`) embedded in Advanced Color Studio. Touching or dragging the wheel selects hue and saturation while preserving the current HSV value. The wheel marker follows changes made by HSV/HSL sliders and palette swatches; its rendered color field refreshes when brightness changes.
- **Palette editing**: rename a saved palette, replace its colors with the currently selected harmony, move palettes up/down, load a palette's first color, and delete palettes.
- **Project-level color library snapshot**: saved palettes and individual swatches are encoded in the editable `.ava` project's existing tool-settings JSON. The snapshot is refreshed from the app color library before project export and after color-library edits/imports.
- **Project restore**: opening Color Studio in a project with an embedded color-library snapshot uses that project's palettes and swatches instead of silently replacing them with the device-wide library. Projects without a snapshot continue to use the existing app-level library.
- Stage 30 JSON import/export and validation remain unchanged.

## Validation

- `AdvancedColorStudio.kt`, including the new Android `View` implementation, compiled with `kotlinc` against minimal Android API stubs.
- Stage 30 source ZIP passed `unzip -t` before modification.
- The final ZIP is checked with `unzip -t` after packaging.
- Full Android Gradle build and physical-device testing were not performed. The source bundle does not include the complete Gradle project, manifest/resources, or dependencies.

## Limitations

- The color wheel is a hue/saturation disc, not a full 2D HSV square; brightness is adjusted with the existing value/lightness controls.
- The project embeds palettes and saved swatches, but recent-color history remains device-level and is not embedded.
- Existing project files without a color-library snapshot remain compatible and fall back to the device library.
- Palette replacement uses the currently selected harmony; it is not yet a freeform per-swatch palette editor.
