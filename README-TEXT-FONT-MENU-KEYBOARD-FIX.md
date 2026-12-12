# Text Font/Weight Menu Keyboard Fix

The compact font-family (R) and font-weight (L) dropdowns in the Add Text dialog now use non-focusable Compose popup windows. This prevents the dropdown popup from taking input focus away from the text field, so opening either menu should no longer dismiss the Android keyboard. The selected font/weight still updates the text editor as before.

No text rendering, layer, Gallery, or save behavior was changed.
