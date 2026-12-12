# AVA Stage 29 — Advanced Color Picker & Palette System

Stage 29 adds a dedicated Advanced Color Studio to the quick tool palette and supplies reusable color-space and harmony utilities.

## Implemented

- **HSV controls**: hue (0–359), saturation and value sliders, with a live color preview.
- **HSL controls**: switch to hue, saturation and lightness sliders while retaining the selected color.
- **HEX input/output**: accepts `#RGB`, `#RRGGBB` and `#AARRGGBB`; displays the selected color as `#RRGGBB`.
- **Color harmony generator**: complementary, split-complementary, analogous, triadic, tetradic and monochromatic sets.
- **Tints and shades**: generates a seven-step lightness ramp from the selected color.
- **Named saved palettes**: save the generated harmony under a custom name, load a palette's swatches, and delete palettes. Palette data persists in SharedPreferences across app launches.
- **Quick tool integration**: the new Color Studio tile is available beside Gradient Studio.
- **Apply to brush**: applies the chosen/HEX color to the active brush and updates the toolbar swatch.

## How to use

1. Open Tools → Color Studio.
2. Adjust HSV or HSL sliders, or enter a HEX value.
3. Choose a harmony family and tap a generated swatch to make it the current color.
4. Tap a tint/shade swatch for a lighter or darker variant.
5. Enter a palette name and tap **Save harmony** to store the generated set. Saved swatches can be tapped individually; **Use** selects the first color in that saved set.
6. Tap **Apply color** to set the active brush color.

## Technical notes and limitations

- The color wheel remains available through the existing color picker; this stage adds precise HSV/HSL controls and palette management rather than replacing that component.
- Harmony swatches are generated from the currently selected hue and HSV saturation/value. They are color suggestions, not perceptual gamut-optimized palettes.
- Saved palettes are stored in app SharedPreferences, not embedded into `.ava` project files or exported as standalone palette packs yet.
- Applying a color changes the active brush color only; it does not recolor existing artwork.
- The supplied source snapshot is partial and does not contain the full Gradle project/resources/dependencies. Full Android Gradle build and physical-device testing were not possible.

## Validation

- `AdvancedColorStudio.kt` compiled with `kotlinc` against a minimal Android `Color` API stub.
- Color-space conversion, HEX parsing, harmony generation and shade generation were smoke-tested.
- ZIP integrity was checked after packaging.
