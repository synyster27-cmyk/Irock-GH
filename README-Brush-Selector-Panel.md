# Brush panel: ibisPaint-style master/detail selector

- New `BrushSelectorPanel.kt` replaces the stacked-slider Brush popup.
- Layout: preview card (checkerboard, lock, brush name) > Basic/Custom/Online tabs + search > category rail | brush list > pinned Thickness/Opacity.
- Category rail filters the list; "+" adds to Custom (same `favorite_styles` prefs as the library dialog); ">" opens that brush's blur + advanced parameters.
- Lock icon: keep thickness/opacity when switching brushes.
- Menu (⋮) keeps access to save/import/export via the existing library dialog.
- Watercolor category now also includes Oil Paint and Flat Brush.
