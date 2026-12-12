# Magic Wand Selector Panel

- Replaced the generic Android Magic Wand settings panel with a Compose panel in the same visual family as the current Eraser selector.
- Added a white preview card, white options card, selection-mode/boundary/reference choices, toggles, and pinned custom tolerance/expand/gap sliders.
- Settings remain directly backed by the existing `MemeCanvasView` Magic Wand properties; reset restores the existing defaults.
- Removed the old generic Magic Wand `SeekBar`/`Switch` dialog and inline panel paths. The legacy tool-grid entry now opens the Compose selector.
- The Magic Wand selection engine, canvas gestures, and selection action toolbar are unchanged.
