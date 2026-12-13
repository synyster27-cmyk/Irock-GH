Ibis Paint X Shape Tool panel match (v17)

Files: ShapeToolPopover.kt (rebuilt), ShapeToolState.kt (per-shape options), ShapeToolButton.kt (icon per shape),
MemeCanvasView.kt (shape commit / preview / brush replay), MainActivity.kt (popup size + position), ShapeGeometryEngine.kt (corner range).

Panel (measured from the 8 reference screenshots, dp)
- 277 wide, 16 corners, translucent #242424 (60%), caret under the toolbar button, panel right-aligned with a 3dp screen gap.
- 17sp "Shape Tool" title (32.5 high); darker inner box (31% black, 8 corners) inset 7.5.
- 4 x 3 grid, 61.6 x 28 cells, 1dp white separators. Selected cell = white with dark icon, others #444 with white icons.
  Order: OFF, Line, Rectangle, Circle / Polygon (hexagon icon), Arrow, Ellipse, Rounded Rectangle / Bezier (S), Polyline, Speech Bubble.
  Yellow dot on Arrow, Rounded Rectangle, Speech Bubble and on the Smart Shape label.
- Rows are 39 high, 17sp labels, 46 x 27 toggles (off #A6A6A6, on #396AAC, white thumb). Disabled rows are dimmed
  (54% label, on-track #23436A, grey thumb).
- Polygon shows the "Corners" slider (3..32, black round -/+ buttons, same RulerSlider block as the Ruler panel).
- Fill Color swatch 70 x 26 with 1dp white border; tap opens the ibis colour wheel.

Per-shape settings (each shape remembers its own switches, like ibis)
- Draw Line by Brush: default ON for Line and Bezier, OFF for the others.
- Fill, Anti-aliasing, Fill with Current Color, Fill Color. Anti-aliasing / Fill with Current Color / Fill Color are dimmed
  until Fill is on; Fill Color is dimmed again while Fill with Current Color is on. Anti-aliasing defaults: OFF for
  Rectangle, ON for the others (as in the screenshots). Fill default colour is black.
- Line and Arrow only have Draw Line by Brush (no fill). Bezier and Polyline can be filled (the open path is closed for the fill only).
- Rounded Rectangle shows a "Corner Radius" slider. OFF shows Smart Shape + the black "Smart Shape Settings" pill
  (expands the hold delay and the four recognition switches).

Functions
- Draw Line by Brush: after the (optional) fill is painted into the layer, the outline is replayed through the normal brush
  pipeline as synthetic touch events, so the current brush, size, opacity, Alpha Lock, selection restriction and rulers/symmetry apply.
  Stabilizer is bypassed for the replay. Fill and outline are two undo steps.
- Off: plain vector stroke in the current colour and size, filled with the per-shape fill settings.
- Fill with Current Color OFF uses Fill Color; ON uses the current drawing colour.
- Toolbar button: white outline square + circle when OFF; light-blue solid square with the solid icon of the selected shape otherwise.

Not compiled or device-tested here (no Android SDK / Gradle network in the sandbox).

v17 fix - thin white grid lines on the canvas
- Cause: LayerTree.renderCachedRegion composites 256x256 tiles with an anti-aliased paint; at fractional zoom the feathered tile
  edges let the paper show through as hairlines every 256 document px (horizontal, sometimes vertical).
- Fix: tile paint is no longer anti-aliased and each tile overlaps its right/bottom neighbour by ~0.6 screen pixel.
