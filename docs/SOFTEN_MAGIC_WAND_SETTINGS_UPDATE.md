# Soften and Magic Wand Settings Update

- Soften now has its own persisted Brush Size (5–200 px) and Strength (1–100%) sliders in the contextual tool-settings bar. Its values are independent of Smudge, Brush, and Eraser settings.
- Soften uses its own settings when constructing the blur stroker. Its round canvas cursor uses the independent Soften brush diameter and refreshes when the size slider changes.
- Magic Wand now uses the contextual settings bar instead of a tolerance dialog. Brush Size is not shown; Tolerance is 0–255 (default 30), and Feather is 0–20 px (default 0).
- Magic Wand tolerance is passed directly to the connected-region color-distance test. Feather applies a separable Gaussian blur to the ALPHA_8 selection mask after the new region is added.
- Soften size/strength and Magic Wand tolerance/feather persist independently in app preferences.

ZIP integrity can be checked separately; Android compilation/device behavior still requires the project's GitHub Actions build and device testing.
