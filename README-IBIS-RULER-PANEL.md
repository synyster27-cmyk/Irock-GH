Ibis Paint X Ruler panel match

- RulerToolPopover.kt rebuilt: 277dp panel, 16dp corners, darker header block over lighter body, top caret under the toolbar button,
  17sp titles, black 33dp icon bars with 33dp drawn vector icons (OFF, Straight, Circular, Elliptical, Radial / Mirror, Quad Mirror,
  Kaleidoscope, Array, Perspective Array), blue selected state, "Ruler Color" box with glossy 71x26 swatches (Ruler red, Symmetry blue).
- New ruler types "Quad" (4-way mirror, fully wired into stroke symmetry + guide overlay) and "Perspective" (grid guide, like Array).
- MainActivity.toggleRulerTool positions the panel under the button with the caret aligned to it.
- Not compiled or device-tested here.

Update 2 - ruler functions and canvas look
- Tapping a ruler icon selects it (a first ruler is created automatically) and opens the ibis "Add / Select / Delete <type> Ruler" list under the bar.
  Add = new ruler, Select = cycle to the next ruler (or tap another ruler's centre on the canvas), Delete = remove the selected one (OFF when none left).
- Several rulers per type are supported; rulers of other types stay visible as faint grey guides.
- Canvas: Straight = field of parallel red lines + centre and two rotate handles; Circular/Elliptical = outline with centre, radius, and rotate handles;
  Radial = 32 rays with centre + rotate handle. Guides cover the whole workspace.
- Drawing: Straight strokes run parallel to the ruler through the stroke start; Radial strokes follow the ray through the start; Circular/Elliptical follow the nearest ruler.
- Default circle/ellipse sizes now scale with the document (circle = 70% of the short side).
- Ruler colour pickers open the ibis colour wheel.

Update 3 - Perspective Array ruler
- Selecting Perspective Array opens the ibis settings box under the symmetry bar: "Perspective Array Ruler" caption, Division X / Y / Z (1-10, default 3),
  Phase (-100..300%, default 0.0%) and three Initial Position buttons (1-point, 2-point, 3-point).
- Canvas: an open perspective box drawn with real perspective (RulerPerspective.kt). Inner faces show their cell grids; Division X/Y/Z subdivide the axes,
  Phase shifts every second row of cells. Handles: centre (move), corner circle (size), stem circle below (roll). Lock and show/hide buttons sit bottom-left.
- Drawing: a stroke started in a cell is copied into the other cells of that face with a projective transform (nearest 64 cells, for speed).
  Stroke copies use android Matrix perspective values (RulerSymmetryTransform.full).
- Not compiled or device-tested here.


Update 4 — contextual ruler settings and selection behavior
- Added Radial/Rotation Ruler Division (default 36) and Phase controls. Division and phase now update both the radial guide rays and radial stroke snapping.
- Added Mirror Phase, Kaleidoscope Division (default 36) + Phase, and Array Division X/Y (default 3) controls.
- Added Array Initial Position 3×3 selector; array strokes now replicate across the configured X/Y cell grid using the selected origin.
- Settings are contextual: the selected ruler type shows only its own settings; OFF hides the contextual section and the canvas guide.
- Ruler panel surfaces now use translucent gray layers so the canvas guide remains visible underneath, matching the supplied references more closely.
- Validation performed: source inspection and ZIP integrity checks. Android Gradle compilation/device testing was not available in this environment.

Update 5 - ruler panel rebuilt to the ibis reference (replaces Update 4's contextual panel)
- The Ruler row and the Symmetry Ruler row are now independent, as in ibis: each has its own OFF (blue when selected). OFF removes that row's guides
  from the canvas and collapses its settings box so the panel returns to its default size.
- Symmetry row = Mirror (Phase), Kaleidoscope (Division 2-80 default 36, Phase), Rotation (Division, Phase), Array (Division X/Y, Initial Position),
  Perspective Array (Division X/Y/Z, Phase, three Initial Position presets). Each shows its own caption ("Kaleidoscope Ruler" ...).
- Phase rotates the guide by that percentage of one division; Mirror/Kaleidoscope/Rotation copies follow it. Kaleidoscope mirrors every second sector.
- Array: grid with eight resize handles + centre handle; Initial Position opens a cell picker, the chosen cell is outlined and every other cell gets a copy.
- Metrics measured from the screenshots: 277dp panel, 30dp titles, 33dp black icon bars (OFF left, icons right at 33.5dp), bars lose their bottom
  corners while a menu/settings box is attached, 56.5dp slider blocks drawn in one view (RulerSlider), 56dp Initial Position row, translucent layers.
- Ruler menu (Add / Select / Delete) unchanged. Not compiled or device-tested here.
