# Brush panel — separate Blur row

- Added a dedicated Blur slider row directly below Opacity in the unified ibis-style Brush panel.
- The row writes to the active brush's existing edge-softness/hardness engine (`brushHardness`), using an intuitive Blur value (0% = hard edge, 100% = maximum softness).
- Updates the shared brush settings state and invalidates the canvas immediately.
- Kept Blur independent from brush opacity and thickness. The separate canvas Soften/Blur tool remains unchanged.
