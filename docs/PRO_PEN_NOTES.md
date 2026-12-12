# Pro Pen (line-art pen)

Brush Studio -> style chip **Pro Pen** (first in the list). Hard round brush, fixed width, never softened by Hardness,
uses the Opacity slider. While it is selected the Smoothing slider is replaced by:
- **Stabilizer 0-100%** (saved, default 60). The pen trails the finger and glides through wobble. At the end of a stroke it
  catches up to where the finger lifted, so lines don't end short.
- **Close gaps ON/OFF** (saved, default ON). If a stroke ends within ~3 line-widths of where it started (and is long enough
  to be an outline, not a dot/scribble) the loop is closed with a straight segment, so Bucket Fill can't leak out.
  Only closes a stroke against its own start; gaps between separate strokes still need closing by hand.

Suggested outline workflow: Pro Pen on its own layer (Opacity 100) -> Fill tool, "Fill below lines" ON -> shading layer on top.
Code: BrushStyle.PRO_PEN (EditorModels), BrushTool.configure, MemeCanvasView advanceStroke/finalizeProPenStroke, MainActivity brush panel.
