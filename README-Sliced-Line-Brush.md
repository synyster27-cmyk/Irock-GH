# Sliced Line brush (ibis Paint X)
New BrushStyle.SLICED_LINE, listed under Sketch. tools/SlicedLineEngine.kt draws a stroke tapered at both ends from many bristle streaks
(random start/stop, small dry breaks). Rendered when the stroke is committed (live preview is a plain thin line).
Hook: MemeCanvasView stroke-commit branch. Not compiled here (no Gradle network).
Tuning: streak count `k`, streak width `sw`, taper length `tl` in SlicedLineEngine.
