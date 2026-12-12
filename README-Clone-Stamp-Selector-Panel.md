# Clone Stamp Selector Panel

- Clone Stamp uses the existing Eraser-family Compose selector panel, with Clone-specific title, preview label, source-point instructions, edge-feather control, strength, thickness, and Reset Source Point action.
- The Clone Stamp remains backed by the existing `CanvasTool.HEALING_CLONE` / `HealingCloneEngine`; no pixel-copy or canvas gesture logic was changed.
- The context-settings button now routes Clone Stamp directly to the Compose `TOOL_PROPERTIES` panel.
- Removed the old generic native Android Clone/Healing controls from `ToolPropertiesPopup`; Clone Stamp no longer falls back to stacked native sliders.
- Healing, Brush, Eraser, Smudge, Soften, Magic Wand, and Select by Color implementations were otherwise left unchanged.
