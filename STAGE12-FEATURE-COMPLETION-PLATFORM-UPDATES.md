# Stage 12 — Feature Completion and Platform Updates

## Scope

This stage implements the previously stubbed Color Range command and updates the build toolchain/dependencies conservatively. It does not redesign the editor or change existing editor panels, tool appearance, layer workflows, brush engines, rendering algorithms, undo/redo, Gallery, project persistence, or export behavior.

## Color Range selection

- The Selection Area popover's existing **Color Range** item now opens a compact settings dialog.
- Fuzziness is adjustable from 0% to 100%.
- **Sample on Canvas** activates the existing Select By Color interaction; the next canvas tap samples the visible color and generates the selection.
- The selection respects the current Set/Add/Subtract mode and the configured reference composite (`Current Layer`, `Specific Layer`, or `Canvas`) through the existing sampling path.
- The selection remains a mask; no artwork pixels are modified.
- The existing Select By Color tool now delegates mask creation to `ColorRangeSelectionEngine`.
- Mask generation reads one bitmap row at a time rather than allocating a full-canvas `IntArray`. This reduces temporary pixel-array memory while retaining the existing Euclidean RGB threshold and alpha exclusion semantics.
- Five regression tests cover exact matching, fuzziness, transparent pixels, whole-image mask creation, and clamped sample coordinates.

## Build and dependency updates

| Component | Previous | Stage 12 |
|---|---:|---:|
| Android Gradle Plugin | 8.7.3 | 8.13.2 |
| Gradle used by Codemagic | 8.9 | 8.13 |
| Kotlin Gradle plugins | 2.0.21 | 2.3.0 |
| compileSdk | 35 | 36 |
| targetSdk | 35 | **35 (intentionally unchanged)** |
| Compose BOM | 2024.12.01 | 2026.04.01 |
| Activity / Activity Compose | 1.10.0 | 1.13.0 |
| Lifecycle ViewModel KTX | 2.8.7 | 2.11.1 |
| Core KTX | 1.15.0 | 1.19.1 |
| Kotlin Coroutines Android | 1.9.0 | 1.10.2 |

The Compose BOM is intentionally pinned to the April 2026 release (Compose 1.11 line). Compose 1.12 and later require compileSdk 37 and a newer AGP generation; moving to those would be a larger toolchain migration and is not needed for API 36 compilation.

ONNX Runtime Android 1.20.0, bundled ML Kit Text Recognition 16.0.1, JUnit, and Robolectric were retained. Their update/removal requires a separate native-runtime/model and feature-usage audit; this stage does not risk changing image-processing or text-recognition behavior.

The Codemagic workflow continues to download the pinned Gradle distribution and verify its published SHA-256 before running the regression-gated build script.

## Android 16 / API 36 targetSdk evaluation

- `compileSdk` is 36 so the project can compile against Android 16 APIs.
- `targetSdk` remains 35. No target-36 runtime behavior is opted into in this stage.
- Android 16 target-36 edge-to-edge enforcement must be tested in the editor and Gallery before raising targetSdk. Gallery currently explicitly uses `WindowCompat.setDecorFitsSystemWindows(window, false)`; MainActivity inset handling still needs a full device review.
- `GalleryActivity` still overrides deprecated `onBackPressed()`. Before targetSdk 36, its selection-mode back handling should move to `OnBackPressedDispatcher` / predictive-back-compatible APIs. MainActivity already registers an `OnBackPressedCallback` for transform handling.
- Both activities request portrait orientation. For targetSdk 36, Android 16 ignores the `screenOrientation` request on displays with smallest width at least 600dp; the app may rotate or resize on tablets, unfolded foldables, and desktop windows. This is a concrete compatibility blocker until the editor and Gallery are verified in those layouts.
- Test system-bar insets, dialogs/popups near screen edges, canvas workspace bounds, Gallery selection-mode back navigation, transform cancellation, import/export flows, and large-screen behavior on Android 16 before changing targetSdk. Android's guidance specifically recommends testing on tablet and foldable emulators and preserving state through activity recreation/window resizing.

## Explicit non-goals / preserved behavior

- No editor layout, toolbar, icon, panel, or color-theme redesign.
- No changes to brush, pressure, taper, Smudge, Soften, Fill, selection painting, layer compositing, tile rendering, or undo/redo algorithms.
- No change to the transparent-canvas model, imported-photo resolution, `.ava` format, Gallery New/Edit flow, or recovery.
- No targetSdk 36 behavior changes in this stage.

## Verification status

- Static source and Gradle declaration review: completed.
- ZIP integrity and archive-root layout: checked after packaging.
- New tests: added; not executed in this environment.
- Full Android Gradle build: not executed because this environment has no Android SDK and no Gradle installation. Codemagic must run the regression suite and assemble the APK before this stage is considered build-verified.
