# ibisPaint-style Color Window Layout Fix

- Reworked the floating color window to retain its dedicated dark neutral surface rather than being recolored by the generic app theme adapter.
- Increased the color wheel's available display area and expanded the popup width/height budget.
- Tightened RGB/HSB channel and opacity rows so the bottom Palette / RGB / HSB tab bar remains visible without scrolling on typical phone layouts.
- Kept the existing live brush-color update, alpha control, saved palette, canvas eyedropper, and color-history callbacks.
- RGB remains the initial tab, matching the supplied ibisPaint X reference screenshot.
