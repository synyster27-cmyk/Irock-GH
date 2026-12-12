# ibis-inspired Smudge cursor and settings panel

- Replaced the Smudge tool's generic Android AlertDialog/SeekBar settings route with the same compact floating tool-properties popover used by the editor.
- Added an ibis-inspired Smudge control panel with a live tip-size preview and thin custom tracks with +/- nudge buttons for Thickness, Strength, Edge Hardness, and Opacity.
- Added selectable texture presets and a collapsed More Smudge Settings section for texture opacity/scale/angle, pressure and speed sensitivity, and texture behavior toggles.
- Kept the existing SmudgeStroker and all existing Smudge settings/engine behavior; the UI writes directly to the existing canvas properties.
- Added a high-contrast circular on-canvas Smudge cursor: accurate brush diameter, dark/white outline, hardness-sensitive dashed inner edge preview, and center point. It follows the active touch/stylus position while drawing.
- The old `showSmudgeSettings()` AlertDialog route now selects Smudge and opens the unified properties popover instead.

Android compilation/device testing was not performed in this environment because no Gradle wrapper or system Gradle executable is present.
