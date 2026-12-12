# Blur popup: matched to the Eraser selector panel

- New `BlurSelectorPanel` (in `BrushSelectorPanel.kt`) replaces the View-based Blur/Soften panel in the Compose popover.
- Layout mirrors `EraserSelectorPanel` (and the Smudge panel): title + Done check, checkerboard preview card, type list with ">" detail page, pinned sliders.
- Blur types are the same four as the Eraser: Blur (Hard) / Blur (Soft) / Square (Hard) / Square (Soft) = tip shape x edge hardness (100 / 25).
- ">" detail page (now the full engine feature set): Edge hardness, Blur amount; Start / Middle / End blur and Jitter blurring; Round/Square tip shape; Texture presets, opacity, scale, angle and the three texture toggles; Pressure and Speed sensitivity.
- The detail area grows to 260dp while open (also applied to the Smudge panel) so the longer lists are usable.
- Pinned (IbisSlider + round -/+ steppers): Thickness (2-200), Strength (1-100), Opacity (1-100).
- New `BlurAccess` interface (like `EraserAccess`), implemented by `MainActivity.createBlurAccess()`; values still write straight to the existing `canvas.soften*` properties. No engine changes.
- `composeToolOpacity()` / `setComposeToolOpacity()` now handle `CanvasTool.SOFTEN` so the shared Opacity slider works for Blur.
- The old View-based `createBlurPropertiesPanel()` stays as a fallback when `blurAccess` is null.

Not compiled or device-tested (no Kotlin compiler / Gradle available here).

## Update: two-step layout (like the Bucket tool)
- The Blur popup is now a compact quick panel (preview card, type list, pinned Thickness / Strength / Opacity) with a **gear** next to the Done check.
- The gear swaps it for a separate "Blur settings" popup: live preview on top, all detailed settings in a scrolling white card beneath. Its check button returns to the quick panel.
- The settings popup is height-limited to (screen height - 190dp), the same rule `BucketSettingsPanel` uses, so it can never cover the whole screen.
- The per-row ">" buttons and the 260dp inline detail page were removed; rows now just select the type.
- New shared helpers in `BrushSelectorPanel.kt`: `PanelHeader`, `PreviewCard`, `SettingsShell`, `PinnedThreeControls`, plus a "gear" glyph in `UiGlyph`.

## Update: compact headers and taller settings popups (Samsung A06)
- Settings popups (Bucket, Smudge, Blur) now use `screenHeightDp - 160` as their max height (was 190).
- Tool titles in popup headers (Brush, Eraser, Bucket, Smudge, Blur) are 16sp (were 20-22sp); header rows are 34dp and their buttons 34-36dp.
- Bucket settings rows slightly tighter: switch rows 40dp, slider rows 36dp, reference-layer card 76dp, card padding/spacing reduced.

## Update: Bucket settings
- Removed the "Auto Layer Setup" button from the Bucket settings popup; "Fill from Hints" now spans the full width. (`BucketAccess.autoLayerSetup()` is left in the interface, unused by the panel.)

## Update: Bucket settings sized to match ibisPaint
- Popup width 81% of screen (was 88%), right margin 4dp; outer/card padding 9dp / 8dp.
- Segmented bars 30dp tall (were 42/38dp), switch 50x28dp (were 60x34dp), Reset 40dp.
- Labels 16sp (were 17sp), value readouts 14sp (were 15sp), section headings 16sp.
