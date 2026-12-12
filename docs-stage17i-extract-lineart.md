# Stage 17I — Extract Lineart (Remove White)

Added **Extract Lineart (Remove White)** to both Layer actions menus.

The action processes the active PaintLayer or ImageLayer bitmap in place (or an ARGB_8888 replacement when required). It calculates Rec. 709 luminance and applies a smooth alpha falloff between luminance 0.72 and 0.97: dark ink remains opaque, bright paper becomes transparent, and intermediate antialiased pixels receive proportional transparency. Existing pixel alpha is preserved multiplicatively.

Locked and alpha-locked layers are rejected. A unified document-history checkpoint named `Extract Lineart (Remove White)` is created before pixel mutation, so the entire operation is one Undo step. If there are no pixels to change, no history checkpoint is added.
