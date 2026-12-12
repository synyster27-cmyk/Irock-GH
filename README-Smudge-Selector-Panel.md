# Smudge popup: matched to the Brush / Eraser selector panels

- New `SmudgeSelectorPanel` (in `BrushSelectorPanel.kt`) replaces the View-based `ToolPropertiesPopup("smudge")` in the Compose popover.
- Layout mirrors `EraserSelectorPanel`: title + Done check, checkerboard preview card, type list with ">" detail page, pinned sliders.
- Smudge "types" are the six texture presets (Solid, Canvas, Diagonal, Crosshatch, Dots, Grain), each with a live sample stroke.
- ">" detail page: Edge hardness, Texture opacity/scale/angle, Pressure and Speed sensitivity, and the three texture toggles (replaces "More Smudge Settings").
- Pinned (same IbisSlider + round -/+ steppers as Brush/Eraser): Thickness (2-200), Strength (1-100), Opacity (1-100).
- New `SmudgeAccess` interface (like `EraserAccess`), implemented by `MainActivity.createSmudgeAccess()`; all values still write straight to the existing canvas smudge properties. No engine changes.
- `ToolPropertiesPopup` smudge code is left in place as a fallback when `smudgeAccess` is null.

Not compiled or device-tested (no Kotlin compiler / Gradle available here).

## Update: two-step layout (like the Bucket tool)
- The Smudge popup is now a compact quick panel (preview card, type list, pinned Thickness / Strength / Opacity) with a **gear** next to the Done check.
- The gear swaps it for a separate "Smudge settings" popup: live preview on top, all detailed settings in a scrolling white card beneath. Its check button returns to the quick panel.
- The settings popup is height-limited to (screen height - 190dp), the same rule `BucketSettingsPanel` uses, so it can never cover the whole screen.
- The per-row ">" buttons and the 260dp inline detail page were removed; rows now just select the type.
- New shared helpers in `BrushSelectorPanel.kt`: `PanelHeader`, `PreviewCard`, `SettingsShell`, `PinnedThreeControls`, plus a "gear" glyph in `UiGlyph`.
