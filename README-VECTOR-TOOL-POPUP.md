# Vector in the Tool popup

- "Vector" is now an entry in the Tool popup (and the legacy Tool Select grid). Picking it creates a Vector Layer if needed and activates the Vector Pen.
- The old "Vector tools" bottom-toolbar button and the contextual vector shortcuts on the bottom toolbar were removed.
- Tool Properties for the vector tools is now an ibisPaint-style panel (VectorToolPanel.kt): a Mode row on top and a black tool strip (Pen / Select / Vertex Edit / Vector Eraser) below. The active tool is blue; tapping another tab switches tool.
  - Pen: thickness slider.
  - Select: single/multi mode toggle, Select all, Deselect, Duplicate, Delete.
  - Vertex Edit: handle mode (Smooth/Normal/Angular), Add/Delete node, To smooth/corner, Simplify.
  - Vector Eraser: Partial/Entire/Intersect mode and size slider.
- Not built or run on a device.

# Smudge performance / memory
- Touch moves are coalesced (max 2 queued tasks, newest point wins) so the worker backlog can no longer grow without limit; finger-up no longer blocks the UI thread waiting for it.
- The per-stroke full-document "below" cache is skipped when the heap cannot afford it.
- Texture sin/cos computed once per stroke instead of per pixel; stamp spacing widens for large brushes.
- Blur (Soften) got the same treatment: texture trig hoisted, per-pixel pressure factor hoisted, wider stamp spacing and a lower stamps-per-segment cap for large brushes (weight compensated so strength feels the same).

# Live brush-size ring
- Dragging any brush/eraser/smudge/blur/healing/special size slider now shows a Photoshop-style ring with its true diameter ("NN px") at the centre of the screen for ~1.3 s.
- While touching, the ring follows the finger (Brush, Smudge, Blur) and follows stylus/mouse hover.

# Merge Down
- The layer to merge into is now found through the layer tree (the sibling directly beneath in the same folder) instead of the previous entry of the flat list.
- Layers with different bitmap sizes (photos, text, extracted line art) are baked into a document-sized bitmap instead of failing.
- Every Merge Down entry point now shows why it could not merge (folder/adjustment layer below, no layer below, memory) instead of failing silently.

# Gallery project "file is missing" / blank thumbnail
- New Gallery projects now write their (blank) .ava + thumbnail immediately, so an entry can no longer exist without a project file.
- Edit no longer stops at "The saved project file is missing" when a recovery checkpoint exists; it restores the checkpoint.
- Saving no longer deletes the previous .ava before the new one is in place, and out-of-memory errors while saving are caught (the recovery checkpoint is then used) instead of crashing.
