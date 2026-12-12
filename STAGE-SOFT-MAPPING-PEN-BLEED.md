# Soft Mapping Pen (Bleed)

New brush `BrushStyle.SOFT_MAPPING_PEN_BLEED`, listed right after "Mapping Pen" (categories: All, Comic, Ink).

It is a fine mapping-pen line (same pressure/speed taper family as Mapping Pen) with a slightly irregular, "bled" edge
instead of a razor-straight one:

- a faint wider halo (about 34% opacity) that feathers the edge,
- a few tiny specks hugging the edge,
- a gentle width wobble on the main line (about +/-10%).

The wobble is derived from distance along the stroke, so a stroke looks identical every time it is re-rendered.
Each layer is drawn opaque and composited once (`saveLayerAlpha`), so overlapping segments never create darker beads.

Tuning knobs in `tools/InkEngine.kt`, `Kind.MAPPING_PEN_BLEED`: profile width 0.55, halo scale 1.55 / alpha 0.34,
body jitter 0.10, speck density (`hash(...) > 0.45f`).

Files: `EditorModels.kt`, `tools/InkEngine.kt`, `tools/BrushTool.kt`, `MemeCanvasView.kt`, `BrushSelectorPanel.kt`, `MainActivity.kt`.
Not compiled or device-tested (no Android SDK here).
