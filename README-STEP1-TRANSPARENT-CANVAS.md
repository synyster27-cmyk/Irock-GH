# Step 1 — Transparent Canvas Foundation

- New canvases start with a transparent editable `Layer 1`, not an opaque `Background` layer.
- The canvas preview (white, light checker, dark checker, transparent/workspace, or selected preview tint) is drawn by the canvas view only.
- Canvas preview colors are not included in `renderComposite()` and therefore are not baked into PNG exports.
- The layer panel's preview controls no longer hide/show layer zero.
- Clear Canvas clears the base editable layer to transparent pixels.
- Existing saved projects are not destructively migrated; their existing layers remain intact.
