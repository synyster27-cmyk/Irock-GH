# Stage 17R — Healing & Clone Tools

## Included
- Added Healing and Clone entries to the Tool Select palette.
- Both tools operate on the currently selected, unlocked raster/image layer.
- First canvas tap sets the source point; the next gesture paints at the destination.
- Clone copies pixels from a frozen source snapshot for the duration of a stroke, avoiding feedback as the destination changes.
- Healing blends the sampled source texture into the destination with a restrained luminance correction.
- Brush Size, Strength, and Edge Feather controls are available in Tool / Brush Properties.
- Destination edits create one undo checkpoint per stroke.

## Interaction
1. Select Healing or Clone.
2. Open Tool / Brush Properties to adjust size, strength, and feather.
3. Tap a clean source area once.
4. Paint over the destination area.
5. Use **Reset Source Point** in Tool / Brush Properties before choosing a different source.

## Scope and limitations
- Works on the active raster/image layer only; it does not sample the merged visible canvas.
- The source snapshot is frozen at the start of each destination stroke.
- Healing is a lightweight pixel-based texture blend, not a content-aware patch-match algorithm. It may show seams on complex edges or strong lighting transitions.
- Clone source alignment is fixed relative to the destination stroke start; there is no aligned/unaligned toggle, source rotation, or source-layer selector yet.
- Android build and physical-device testing were not performed.
