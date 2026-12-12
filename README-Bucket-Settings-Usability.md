# Bucket Settings Usability Update

- Replaced the oversized Bucket Fill settings dialog with a compact, width-limited panel.
- Both the native Bucket entry point and the context-sensitive tool-properties panel now use the same Bucket controls.
- The three common controls are visible first: Tolerance, Expansion, and Gap Recognition. Each has a short plain-language explanation and a compact slider/value readout.
- Advanced controls are collapsed under More Settings and include continuous fill, matching-color fill, unpainted-area recognition, fill-under-line-art, upper-line-art sampling, boundary mode, and reference layer.
- Preserved related actions under Advanced: Eraser Bucket, Surrounding Fill, Surrounding Eraser, Auto Layer Setup, and Auto-Fill from Hints.
- Added Reset to Recommended with explicit values: tolerance 20%, expansion +2 px, gap recognition 1 px, contiguous fill, fill-under-line-art enabled, color boundary, and Canvas reference.
- Removed the previous second, giant settings implementation so the Bucket tool no longer presents two competing settings layouts.

Android build/device testing was not run in this environment; verify on-device before release.
