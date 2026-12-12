# Transform selection confirmation workflow

- Text, imported photo/image, and editable shape layers enter transform-edit mode when created or tapped.
- The transform outline includes delete, rotate, resize, and a bottom-left checkmark control.
- Tapping the checkmark hides the transform controls without flattening or merging the layer.
- Tapping the object again reopens its transform controls; selecting another object activates that object's transform controls.
- Tapping empty canvas exits transform-edit mode.
- Shape Eraser preview has a matching bottom-left checkmark. Confirm hides its transform handles while preserving the pending eraser preview; the existing Apply/Cancel workflow remains responsible for applying or discarding the erasure.
