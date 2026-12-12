# ibis Paint-inspired Color Window

Updated the existing anchored Color window to more closely match the supplied ibis Paint reference:
- Wide floating panel sized relative to the device width rather than a fixed 320dp.
- Larger hue-ring / saturation-value diamond selector.
- Previous/current color previews and live hexadecimal value.
- RGB and HSB tabs with per-channel controls and +/- buttons.
- Opacity slider with percentage readout.
- Palette tab with saved swatches and canvas eyedropper action.
- Color changes remain live on the canvas and update the toolbar swatch.

The existing ColorWindowPopover remains the single color-window implementation.
