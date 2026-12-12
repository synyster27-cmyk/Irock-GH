# Stage 17V - Zoom, pan, multi-finger undo, quick sliders (includes 17S, 17T, 17U)
Replace these 4 files (same paths as in the Stage 17R project):
- EditorComposeShell.kt
- MainActivity.kt
- CanvasEditorBridge.kt
- MemeCanvasView.kt

Use this zip instead of 17S/17T/17U.

Changes
- Canvas now has pinch zoom (0.5x-32x of fit) and two-finger pan. Overlays (grid, rulers) follow the view. "Reset Zoom / Pan" in the View menu works.
- Two-finger tap = Undo, three-finger tap = Redo (finger touches only; a stylus plus palm never starts navigation).
- When a second finger lands, an unfinished brush stroke is discarded (no stray dot, no extra history step). Other tools finish their current gesture normally.
- Always-visible Size and Opacity sliders above the bottom bar (brush, eraser, smudge, blur; opacity only where the tool has it).

Known limits
- No canvas rotation yet.
- With Fill/Smudge/etc., the first finger's action has already happened when the second finger lands, so a two-finger tap undoes that action.
- Not compiled, not run on a device.
