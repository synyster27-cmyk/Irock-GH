# Select by Color Selector Panel

- Replaced the old generic Android AlertDialog/SeekBar settings UI for Select by Color with a Compose selector panel in the same visual family as the current Eraser selector.
- Added a live-style preview card, concise usage/options card, pinned custom Tolerance slider, Reset, and Done controls.
- The tolerance control is directly backed by `MemeCanvasView.selectByColorTolerancePct` (default/reset: 18%).
- The existing Select by Color engine and canvas tap behavior are unchanged: tapping a pixel selects matching colors across the image using the configured tolerance.
- The existing “By Color” entry now opens the Compose panel and activates the Select by Color tool.
- Brush, Eraser, Smudge, Soften, Magic Wand, and their engines/panels were not modified by this update.
