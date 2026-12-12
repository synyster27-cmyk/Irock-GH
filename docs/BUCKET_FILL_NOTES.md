# Bucket Fill tool

Tool bar: new **Fill** button (bucket icon) after Smudge. Settings appear above the tool bar while it is selected.

How to get the clean "colour under black outline" look:
1. Draw the outline with **Pen** on one paint layer (Hardness high, Opacity 100).
2. Select **Fill**, keep **Fill below lines: ON**, and tap inside a region.
3. The colour goes on a separate **Fill** layer created directly UNDER your outline layer (reused for later taps).
   The outline layer stays active and untouched, so you can keep tapping regions.
4. Put translucent shading on a third layer on top with the Brush at 40-60% opacity.

Settings (saved):
- **Tolerance** (0-100%): how different a pixel may be from the tapped one and still count as the same region. Raise it if soft
  anti-aliased edge pixels get left behind; lower it if the fill spills into similar colours.
- **Under lines** (0-8 px): how far the colour tucks under the outline. Growth only goes into outline pixels, so it never leaks
  across a thin line into the next region. 2 px is usually enough; use more for thick outlines.
- **Fill below lines** ON/OFF: OFF paints directly onto the active paint layer (hard-edged flat fill).

Other layers: if a photo/shape/text layer is active, the region is found on the flattened artwork and the colour goes on a
"Fill" layer on top. Fill uses the current colour and the Brush Opacity slider. One tap = one undo step.

Limits: the fill respects only closed outlines (a gap in the line lets colour leak out through it; close the gap or undo).
Large canvases are filled on the main thread (should be well under a second; move to a coroutine if you see a hitch).
Engine: tools/BucketFill.kt (scanline flood fill + grow-into-ink). Logic checked with tests/fill_test.py (Python port).

## Stage 5A core engine update
- Reference source modes now select the active layer, the Reference-Layer-marked layer/folder composite, or the full visible canvas composite.
- Color boundary mode compares RGB values; Opacity boundary mode compares alpha values.
- Gap Recognition closes small breaks in the detected boundary before the scanline flood fill (0–4 px).
- Unpainted Recognition treats transparent seed pixels as one unpainted region regardless of hidden RGB values.
- Expansion supports positive growth into boundary pixels and negative inset/shrink (−8 to +8 px).
- These controls are connected to the Bucket Fill region-finding call. Magic Wand shares the selected sampling source.
- Stage 5A intentionally does not add continuous filling, Fill Under Line, or surrounding fill/eraser tools.
