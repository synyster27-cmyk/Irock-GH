# Healing / Clone Stamp Selector Panel

- Added a Compose selector panel in the same visual family as the existing Eraser panel (dark rounded shell, white live-preview card, white settings card, and pinned custom-slider tray).
- Healing and Clone Stamp share the existing `CanvasTool.HEALING_CLONE` engine and retain their distinct mode selection.
- Exposes existing brush size, strength, edge feather, and source reset behavior.
- Added a `HealingCloneAccess` bridge to the existing canvas properties.
- Routes both `healing` and `clone` tool selections to the Compose panel.
- Leaves the existing healing/clone engine and drawing behavior unchanged.
