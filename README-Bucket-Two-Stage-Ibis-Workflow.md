# Bucket two-stage popup workflow

Updated the Bucket interaction to follow the supplied ibis Paint screenshots:

1. Selecting Bucket opens a compact anchored quick popup. It contains the fill/erase mode shortcuts, a Gap Recognition toggle, and a settings gear.
2. Tapping the gear opens the larger detailed Bucket settings panel. Tapping Done returns to the compact workflow; the detailed panel is no longer the first popup.
3. The detailed panel retains the existing tolerance, expansion, gap recognition, boundary, reference layer, line-art, unpainted recognition, and related fill-tool controls.

The change reuses the existing canvas fill settings and tool actions; it does not replace the bucket-fill engine.
