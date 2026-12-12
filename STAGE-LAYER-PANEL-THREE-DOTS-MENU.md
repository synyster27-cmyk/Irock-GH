# Layer panel ⋮ menu (ibis Paint style)

A ⋮ button now sits under **FX** in the right-hand tool strip of the Layer panel. It opens a light rounded popup
(right edge aligned to the button, growing upward) with one full-width row per action and thin dividers:

| Row | What it does |
|---|---|
| White to Transparent (Grayscale) | White becomes transparent; the rest becomes black ink whose opacity follows darkness. One undo step. |
| White to Transparent (Color) | White is "removed" from a white backing so coloured line art keeps its colour. One undo step. |
| Select Opacity | Selects every non-transparent pixel of the active layer (existing engine function). |
| Rename Layer | Existing rename dialog. |
| Lock Layer / Unlock Layer | Toggles the layer's lock (existing `setLayerLocked`, undoable). |
| Start Solo Mode / End Solo Mode | Shows only the active layer; tapping another layer moves the solo to it. |
| Rasterize | Greyed out for plain paint layers; enabled for photo/text/transformed layers. |
| Save Layer as Transparent PNG | Active layer alone, full canvas size, transparent background, saved to Pictures/AVA. |

## Solo mode safety
Solo temporarily hides the other layers. Undo checkpoints, project save, autosave snapshots and exports all run with
solo suspended (`soloSuspended`), so hidden layers are never written to history or files. Undo/Redo and toggling an
eye icon end solo mode. Add/delete/merge re-sync it.

## Files touched
- `MemeCanvasView.kt`: `whiteToTransparent`, `renderActiveLayerTransparent`, solo mode, `checkpointFor` / snapshot / save / composite wrappers.
- `EditorComposeShell.kt`: ⋮ button, `IbisLayerMenu`, `LayerMenuPositionProvider`, new `LayerItem.locked/rasterizable`, `EditorUiState.soloMode`, new callbacks.
- `MainActivity.kt`, `CanvasEditorBridge.kt`: callback wiring and state publishing.

## Not verified
No Android SDK in the authoring environment: this has not been compiled or run on a device.

---
# Transform button + ibis-style Transform panel

The Layer panel's right strip has a new four-arrow **Transform** icon (top of the strip). It closes the Layer panel and docks
a Transform panel at the bottom of the canvas (the drawing stays visible above it). It transforms the **drawing inside the
layer**, never the canvas size. ✓ applies, ✕ cancels; switching tabs applies the previous tab, like ibis.

- **Translate Scale**: Repeat switch, Translation X/Y (px), Scale (%), Angle, Interpolation (Nearest Neighbor / Bilinear),
  Target (Current Layer / Canvas = every unlocked layer around the canvas centre). Live preview, one undo step.
- **Perspective Form**: the existing four-corner handles; now undoable.
- **Mesh Form**: 4x4 grid (2-10 adjustable) of draggable points; Apply bakes the warp into the layer pixels (one undo step).
  Uses the existing `MeshTransformEngine`.

Files: `IbisTransformPanel.kt` (new), `MemeCanvasView.kt` (panel session, mesh mode, perspective history),
`EditorComposeShell.kt` (icon + callback), `MainActivity.kt` (wiring).

Differences from ibis: no "Operation" zoom/rotate buttons; Interpolation offers the two real Android sampling modes
(Nearest / Bilinear) instead of ibis' extra resamplers. Undo/Redo while the panel is open cancels the open transform.
Not compiled or device-tested (no Android SDK here).
