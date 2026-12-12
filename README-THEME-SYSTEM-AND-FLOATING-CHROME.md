# Ava theme system and floating editor chrome

This update completes the shared theme-token layer and the Matte/Obsidian chrome redesign while retaining the existing editor state, tool callbacks, canvas bridge, and Classic appearance.

## Theme architecture

- Added `ui/theme/AvaTheme.kt` as the single source of truth.
- `AvaTheme` groups `AvaColors`, `AvaShapes`, `AvaMetrics`, and `AvaType`.
- Added `ClassicTheme`, `MatteTheme`, and `ObsidianTheme` plus `LocalAvaTheme` / `ProvideAvaTheme`.
- `AppUiThemePalette` remains a compatibility shim for existing call sites and forwards its values to the selected `AvaTheme`.
- `AppUiNativeTheme` now reads popup colors and radii from the active theme. Classic keeps its original 10dp native-popup radius.

## Reusable primitives

Added themed primitives: `AvaSurface`, `AvaPill`, `AvaIconButton`, `AvaField`, `AvaButton`, `AvaHairline`, and `AvaSheet`. Matte/Obsidian use tiered surfaces, consistent control radii, hairline borders, zero elevation, and 48dp touch targets where the control is a primary thumb target. Existing callbacks and editor state are passed through unchanged.

## Matte / Obsidian layout

- Bottom toolbar is now an inset floating dock with 48dp icon targets, horizontally scrollable overflow, selected tonal pills, and a small accent indicator.
- Top Compose toolbar and native top strip use inset rounded chrome in Matte/Obsidian; control order and listeners are unchanged.
- Popover offsets account for the taller floating dock so panels do not sit underneath it.
- Popovers and dialogs use theme sheet/card radii, tiered colors, 1dp hairlines, and no heavy Matte/Obsidian shadows.
- Add Text, New Canvas, Icon Style, theme selection, exit confirmation, workspace background controls, and native AlertDialogs now read theme tokens.
- The layer stack's row, selected-row, toolbar, divider, and text colors now adapt to Matte/Obsidian instead of retaining light-theme hex values.
- The default workspace around the artboard follows the selected theme until the user has explicitly saved a custom workspace color. Existing custom workspace colors are preserved.

## Classic compatibility

Classic remains the default and keeps its original toolbar layout, native dialog style, original editor colors, and the existing control callbacks. Matte/Obsidian use the new floating layout and visual primitives.

## Validation

- XML resources parsed successfully.
- Modified Kotlin files passed delimiter-balance checks.
- ZIP integrity checked after packaging.
- An Android Gradle build was not run: this project archive does not include `gradlew`, and a system Gradle installation is unavailable in the build environment.
- Matte/Obsidian `MonoIcon` strokes normalize to 1.8dp while Classic retains per-icon stroke values.
