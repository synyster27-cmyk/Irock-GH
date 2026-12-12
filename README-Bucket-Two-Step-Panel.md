# Bucket tool: two-step ibis-style panel

- `BucketPanel.kt` replaces the old View-based Bucket panel and the modal "Bucket" dialog.
- Step 1 (default): compact quick card above the toolbar: 4 mode icons (Fill, Eraser bucket, Surrounding fill, Surrounding eraser), Gap Recognition switch, gear.
- Step 2 (gear): Boundary (Opacity/Color), Strength, Unpainted Recognition, Expansion, Gap Recognition, Continuous Filling, Under Line, Fill Matching Colors, Refer to Upper Layer, Reference Layer (Current/Specific/Canvas + active layer preview, tap to flag as reference), Auto Layer Setup / Fill from Hints, Reset. The check button returns to the quick card.
- Settings go straight to the existing canvas fill fields through `BucketAccess`.
- The Bucket entry in the tool drawer now opens this popup instead of a dialog.
- Tool-state sync: bucket modes now win over `eraserEnabled`, so Eraser Bucket no longer flips the panel to the Eraser tool.
