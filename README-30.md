# AVA Stage 30 — Professional Color Management

Stage 30 extends the Stage 29 Color Studio into a reusable color library with portable palette packs, recent colors, and saved individual swatches.

## Implemented

- **Versioned AVA color-library format** (`ava-color-library`, version 1) containing named palettes and saved swatches.
- **Export library** uses Android's document picker to save a portable JSON file (`ava-color-library.json`).
- **Import library** reads and validates a JSON color library, merges palettes into the existing library, avoids name collisions by suffixing imported names, and merges swatches without duplicates.
- **Import validation and limits**: 512 KB file limit, at most 300 palettes, 1–32 colors per palette, palette names 1–64 characters, and at most 200 saved swatches.
- **Color history** stores the 40 most recently applied colors, most recent first. Colors applied through the Advanced Color Studio and the existing color wheel are recorded.
- **Saved swatch library** stores up to 200 distinct individual colors, with tap-to-select swatches in Color Studio.
- Existing named palette persistence and Stage 29 harmony tools remain intact.

## How to use

1. Open Tools → Color Studio.
2. Use **Save swatch** to add the current color to the personal swatch library.
3. Tap a color in Color history or Saved swatches to select it.
4. Use **Export library** to save palettes and swatches as JSON.
5. Use **Import library** to merge a previously exported AVA color library. Reopen Color Studio after import to refresh its displayed lists.

## Validation and limitations

- `ColorLibraryEngine.kt` compiled with `kotlinc` against minimal JSON and palette API stubs. This validates Kotlin syntax and type usage for the helper, not Android runtime behavior or JSON parser compatibility.
- MainActivity integration was inspected, but the full Android source cannot be compiled from this archive because the supplied project snapshot lacks Gradle build files, resources, and dependencies.
- Android document-picker import/export and on-device persistence were not physically tested.
- Color history is a recent-color list, not a timestamped audit log. Saved swatches and palettes remain in app preferences, not embedded in individual `.ava` projects.
- Imported palettes are merged; existing palettes are not overwritten. Reopen Color Studio after import to refresh the visible palette and swatch lists.
