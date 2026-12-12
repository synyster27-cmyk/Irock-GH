# Brush panel unification

- The bottom toolbar now has one brush-properties control between the tool selector and color swatch; the duplicate standalone Brush Library toolbar item was removed.
- The single Brush popup retains thickness, opacity, brush-type selection, and opens the brush library from within the popup.
- Advanced brush parameters are embedded inline in that same popup. They no longer launch a second Android AlertDialog.
- Advanced controls continue to write to the existing canvas brush properties and brush engine; no duplicate brush state or engine was introduced.
- The advanced parameter section can be expanded/collapsed without closing the main Brush popup.
