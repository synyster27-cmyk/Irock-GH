# Stage 17N — Advanced Text Editor

## Implemented
- Replaced the one-field text prompt with an Advanced Text Editor dialog.
- Added built-in font family selection (sans, condensed, light, serif, monospace, casual and cursive).
- Added text size, bold, italic, left/center/right alignment, outline, drop shadow and line spacing controls.
- Text is rendered with anti-aliasing and subpixel text rendering onto a transparent canvas-sized bitmap, then inserted through the existing image-layer/history path.

## Important limitation
Text is still rasterized when added. This stage improves text creation controls but does not yet provide persistent editable text objects after placement. Editing existing text, per-character formatting, text-on-path and project-level text metadata are not included.
