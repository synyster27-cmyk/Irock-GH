# Transform panel: ibis-style dedicated mode

Problem: tapping Transform in the Layer panel left the top/bottom toolbars on screen and floated a
46%-height sheet over the canvas; the canvas preview drew on top of the sheet.

Fix:
- `EditorUiState.isTransformMode` hides TopToolbar, QuickSliders and BottomToolbar (like ibis).
- The settings panel is hosted in a dock row BELOW the canvas (max 40% / 340dp), so the canvas shrinks to
  fit above it and can no longer cover it.
- Canvas is re-fit once on entering and leaving the mode.
- System Back cancels the transform (same as ✕). ✓ applies.
- `IbisTransformPanel.show(frame)` now fills the frame it is given instead of sizing itself.

## Undo / Redo and angle badge
- Undo/Redo buttons float at the top-left in Transform mode. On Translate Scale they step through slider changes
  (each slider release or +/- tap is one step). On Perspective/Mesh, Undo resets the warp; Redo is disabled.
- The "0.0°" badge shows at the top while the Angle slider is dragged / stepped, then fades after ~0.7s.

## Materials
While a material is pending (placement), top toolbar, quick sliders and bottom toolbar are hidden.
The Placement dock (Scale / Rotate / Opacity, Cancel / Confirm) is in the main column below the canvas.
"Choose another material" opens the thumbnail strip over that same slot.

## View stays the same when leaving a mode
Entering Transform/Material mode re-fits the artwork to the smaller area. Leaving it calls
`MemeCanvasView.keepViewAcrossResize(...)`, so the artwork keeps the same on-screen size, position and rotation
(the canvas simply grows back). Placement itself is stored in artwork coordinates and never changes.
