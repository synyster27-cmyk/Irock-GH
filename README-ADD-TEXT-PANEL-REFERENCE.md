# Add Text Panel Reference Update

Updated `app/src/main/java/com/memelab/editor/AddTextDialog.kt` to use a compact white floating text editor inspired by the supplied reference image.

- Large editable text box at the top with close control.
- Single compact toolbar row for font family, font face, text color, bold, italic, outline, and paragraph alignment.
- Horizontal opacity and font-size controls.
- Shadow toggle with an expandable advanced section for outline width and line spacing.
- Bottom-right Delete and Apply actions.
- Opacity is applied to the text layer color alpha when Apply is selected.

The Delete action clears the current text-entry field; it does not delete an already-created canvas layer.
