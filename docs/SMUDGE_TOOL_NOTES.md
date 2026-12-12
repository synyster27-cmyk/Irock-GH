# Smudge Tool

New dock tool **Smudge** (own icon `ic_smudge`), next to Eraser.

## What it does
Real pixel smudging on photo layers (also works on paint layers). It is not a blur filter and not a paint overlay:
the brush carries a small bitmap of the pixels it picked up and, at every stamp along the drag, blends those
pixels into the layer's own bitmap, then re-loads itself from what is under it. Colours are dragged in the
direction of the stroke like a finger in wet paint.

## Controls
- **Size** - the shared Size slider (2-120 px, view pixels, same units as Brush/Eraser).
- **Strength** (1-100%) - how far the pixels travel. 100% drags the same colour indefinitely; low values give a short, subtle push.
- **Edge** (0-100%) - edge hardness. 100% = crisp rim, 0% = smudge fades out smoothly from the centre.

## Cursor
Thin white circle with a dark outline at the exact brush size. When Edge < 100% a second, fainter inner ring marks
the region of full-strength smudging (Photoshop shows only one ring).

## Engine notes (`tools/SmudgeTool.kt`)
- Premultiplied float RGBA, so smudging across transparent/semi-transparent edges has no dark/white fringes.
- Carried pixels are sampled bilinearly at the exact fractional stamp position -> smooth, no stair-stepping.
- Stamp spacing is a fixed fraction of the radius and per-stamp amounts are derived from it, so Strength feels the
  same at any brush size or drag speed. Fast flicks are capped at 24 stamps per segment.
- Brush stays round on screen even on non-uniformly stretched layers (elliptical footprint in bitmap space).
- One stroke = one undo step; a tap that changes nothing leaves no undo entry.
- Smudging a Shape layer rasterises it (its parametric spec is dropped) so the smudge is not lost on re-edit.
- Text layers are vector, so Smudge shows a "select a photo" hint instead.

## Files touched
`tools/SmudgeTool.kt` (new), `res/drawable/ic_smudge.xml` (new), `EditorModels.kt` (EditorTool.SMUDGE),
`MemeCanvasView.kt` (settings, touch handling, cursor), `MainActivity.kt` (dock button, Strength/Edge sliders, size slider routing).

Verification: logic checked with a line-for-line Python port of the engine; Gradle/Kotlin compilation and on-device
testing were not possible in this environment (no Android SDK / Kotlin compiler / network).
