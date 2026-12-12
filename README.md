# New app: Selection Layer + Smudge/Soften + Bucket Fill

Extracted from "i-Rock layout restored". The original project is untouched.

## Ready to reuse (standalone files, only depend on android.graphics.Bitmap)
- app/.../tools/SmudgeTool.kt   - pixel-dragging smudge engine (SmudgeStroker, SmudgeSettings)
- app/.../tools/SoftenTool.kt   - soften/blur-under-brush engine (SoftenStroker)
- app/.../tools/BucketFill.kt   - scanline flood fill, grow-under-lines, hint seeds (also used by Magic Wand)
- app/.../ui/Studio.kt          - shared dark UI kit (chips, SliderRow, toast) used by the settings bars
- res/drawable                  - tool icons (smudge, soften, bucket, magic wand, eraser) + UI icons + seek bar drawables
- Gradle files, manifest, theme/colors, GitHub Actions workflow (from your old project)

## Reference only (NOT compiled) - code that lives inside the big files and must be ported
reference/MemeCanvasView_excerpts.kt
  - 294-424    Selection Layer: ALPHA_8 mask, undo/redo, invert, clear, save/load session PNG
  - 999-1244   Magic Wand + Bucket Fill (touch handling, region finding, selection-restricted fill)
  - 1383-1401  Smudge/Soften settings
  - 2165-2209  Stroke clipping by selection + dashed boundary path
  - 2936-2950  Selection overlay drawing
  - 3270-3440  Smudge cursor, touch handling, per-layer selection mask (buildSelectionMaskForLayer)
  - 3534-3570  Touch routing for selection editing / restriction
reference/MainActivity_excerpts.kt
  - Tool dock buttons, Smudge/Soften/Fill/Magic Wand settings bars, Selection Layer panel
reference/EditorModels.kt, CanvasElements.kt - types the excerpts rely on (EditorTool, PaintLayer, ImageLayer...)

## Things to know
- Fill code in MemeCanvasView is mixed with your Auto Layer Setup layers (Line Art / Base Fill roles). Strip that if the new app
  doesn't use them.
- Soften is a second mode of the Smudge tool in the old app, so it was included.
- MainActivity and a canvas view are not included, so the project will not build until you write them (manifest points to .MainActivity).
- The old notes say the Android build was never verified here; nothing was compiled for this zip either.
- docs/ has the original notes for each tool.

## Added later: Auto-Fill from Hints
- Moved here from the old app together with the flood-fill engine (BucketFill.kt, ic_bucket). Code: reference/AutoFill_excerpts.kt.
- It depends on the Auto Layer Setup layer roles (Line Art / Color Hints / Base Fill). The old app still has Auto Layer Setup itself;
  you will need those roles here too, or adapt Auto-Fill to your own layer model.
- Old fixed parameters: tolerance 20%, grow 2 px (these were the Fill tool sliders).

## Added later: Auto Layer Setup
- The whole feature moved here too: the 4 layers (Line Art, Shading, Color Hints, Base Fill), the "Auto Layer Setup" button,
  brush-follows-layer (Line Art = Pro Pen, Shading = Airbrush 35%, Color Hints = Pen), the Shade colour row, and the
  Multiply / clip-to-Base-Fill drawing. Code: reference/AutoFill_excerpts.kt and reference/AutoLayerSetup_excerpts.kt.
- Pro Pen itself stayed in the old app (it is a normal brush); the "Close gaps" option was made for Bucket Fill, so you may want
  to copy Pro Pen over as well.

## Added later: Pro Pen, Close gaps, photo/shape transform frame (copied - the old app keeps these)
- Pro Pen: tools/BrushTool.kt + EditorModels.kt are real files; stabilizer, Close gaps and the stroke-end logic are in
  reference/ProPen_excerpts.kt. Close gaps closes an outline loop so Bucket Fill cannot leak.
- Transform frame: the thin rectangle around a photo or shape with 4 corner buttons - X (delete, top-left), rotate (top-right),
  resize (bottom-right), checkmark (bottom-left, hides the frame without flattening). Code: reference/TransformFrame_excerpts.kt.
  Includes Keep proportions and the smart guides (ui/TransformGuides.kt, ic_guides.xml). Docs: docs/TRANSFORM_*.md, SMART_GUIDES_NOTES.md.

## Layer panel
The Layers button opens the Ava layer panel. It supports adding transparent paint layers, selecting layers, thumbnails, visibility, opacity, lock/unlock, rename, duplicate, reorder, and delete (the base/background layer is protected). Undo/redo applies to the currently selected raster layer. Blend modes, FX, merge-down, transform/flip, and editable project persistence are not implemented yet.

## Layer workflow additions

- Layer blend modes: Normal, Multiply, Screen, Add, Darken, Lighten, Overlay.
- Non-destructive per-layer FX: Grayscale, Sepia, Invert, Brighten and High Contrast.
- Merge Down flattens the selected layer with the layer below it.
- Transform controls: nudge, rotate 90°, horizontal/vertical flip, scale and reset.
- Editable `.ava` projects are ZIP containers holding each layer PNG plus JSON metadata (visibility, lock, opacity, blend mode, FX, transform, and image bounds). Use **Save .ava** and **Open .ava** to use Android's document picker.

FX are currently basic per-layer color effects; advanced effect stacks, blur, masks and parameter editing are not included yet. Merge Down is destructive, so save an editable project before merging if you may need the original layers.

## Layer workspace update
The layer button now opens a floating, three-part layer workspace inspired by the supplied ibis Paint X reference: a left thumbnail/quick-action rail, a central stack with a separate Selection Layer row and Background strip, and a right-side operation rail. The bottom bar exposes undo, lock, blend mode, and opacity. Tap a layer to select it; tap its eye icon to toggle visibility; long-press a layer for rename, duplicate, reorder, merge, delete, and transform actions. FX opens the layer effect picker. Selection Layer actions operate on the separate selection mask and do not create an artwork layer.

The panel is an original implementation inspired by the reference layout, not a pixel-for-pixel copy of ibis Paint X. Android APK compilation has not been verified in this environment.

## Additional popup tools
The tool popup now connects Lasso selection, Eyedropper color sampling, Text-to-raster-layer insertion, Frame Divider line drawing, canvas background presets, and vector-style rectangle/ellipse/line drawing. The vector-style shapes are currently rasterized onto the active paint layer; they are not editable Bézier/vector objects. Text is also rasterized when inserted, rather than remaining a live editable text object. Frame Divider currently draws a straight divider line, not an automatic multi-panel layout engine.

## Floating tool palette
The floating two-column tool palette now uses custom-drawn white line icons rather than emoji/Unicode glyphs. Icons are rendered locally by `ToolPaletteIconView.kt` and scale with the tile size. The translucent dark panel, labels, spacing, and tool click actions are retained. The artwork is inspired by the supplied ibis Paint X reference; icons are original approximations, not copied proprietary assets.

## Color wheel and brush library update
- Added a custom hue-ring + saturation/value color picker (`ColorWheelView`).
- Added HEX color entry and quick color swatches in the brush color dialog.
- Replaced the basic brush-type list entry point with a scrollable brush library showing brush names, descriptions and stroke previews.
- Brush selection updates the existing canvas `brushStyle`; color selection updates the active brush color.
- Android build was not run in this environment because a Gradle executable/wrapper is unavailable.

## Photo import
Use **Import Photo** to choose an image from Android's document picker. Ava keeps the decoded source bitmap at its original pixel dimensions and stores a separate display rectangle for its placement on the canvas. The initial rectangle is centered and fitted inside the canvas without stretching or cropping; the aspect ratio is preserved. The imported image is added as its own editable image layer and is included in `.ava` project saves. Transforming the layer changes its display transform/bounds, not the stored source pixel dimensions.

## Professional pen library expansion
- Added Dip Pen, G-Pen, Mapping Pen, Technical Pen, Felt Tip, Brush Pen, Realistic Ink and Monoline to the existing brush-style library.
- Each style has a distinct rendering profile (width, cap/join, alpha and/or subtle path texture) and is selectable from the existing Brush Library popup.
- These are locally simulated brush profiles, not exact proprietary ibis Paint X brush assets or pressure-response curves. Stylus pressure input and per-brush editable parameter panels remain future work.

## Stage 13D – Gradation Special Pens

Added Parallel Gradation Pen (linear foreground-to-transparent gradient) and Concentric Gradation Pen (radial foreground-to-transparent gradient), with opacity and reverse-direction controls, live gesture preview, and undo integration. See `docs-stage13d-gradation-special-pens.txt` for details and limitations.

## Stage 15D — Repeat Transform

See `docs-stage15d-repeat-transform.txt`. Adds per-layer Off / Inner / Horizon / Full repeat modes, independent X/Y repetition, phase controls, and live preview through the layer rendering path. Project serialization and device/build validation remain pending.

## Stage 15E — Folder / Group Transform
- `app/src/main/java/com/memelab/editor/FolderTransformEngine.kt` provides non-destructive group transform previews for folder descendants.
- See `docs-stage15e-folder-transform.txt` for the host integration contract and limitations.
- The engine is not yet connected to the folder context menu or canvas handles.
\n\nStage 15F adds AdvancedTransformControls.kt for numeric position/size, aspect lock, pivot, rotation, skew, flips, snapshot/restore and reset. See docs-stage15f-advanced-transform-controls.txt for integration notes.\n

## Stage 15G — Advanced Transform UI Integration
- Added a dedicated Advanced Transform panel with live numeric position, size, rotation, skew, pivot and flip controls.
- Apply commits; Cancel restores the original layer transform through a canvas transaction.
- Open from the Transform layer dialog using **Advanced controls**. Folder/group and vector integration remain future work. Build/device validation pending.


## Stage 15H — Transform Handles & Visual Feedback

Added `TransformOverlayView`, a standalone on-canvas transform overlay with move, resize, rotate, pivot gestures, proportional corner resizing, transform guides, and live size/angle feedback. See `docs-stage15h-transform-handles.txt` for host integration notes.

### Stage 15I — Canvas Transform Integration

The direct transform frame is now integrated into `MemeCanvasView`: eight resize handles, move, rotate, movable pivot, zoom-aware hit targets, optional aspect lock, and one undo transaction per transform session. Apply keeps the matrix; Cancel restores the session-start state. See `docs-stage15i-canvas-transform-integration.txt` for scope and limitations.

## Stage 16A — Undo / Redo toolbar
The top-left toolbar now contains circular Undo and Redo controls. `MemeCanvasView`
exposes `canUndo`, `canRedo`, and `onHistoryChanged`; `MainActivity` wires these to the
buttons. Full-document layer snapshots provide chronological undo/redo for canvas edits.
See `docs-stage16a-undo-redo-toolbar.txt`.

## Stage 16B — View Menu
Added the ibis-style View Menu toolbar control and popover, shared view settings, non-destructive grid overlay/settings, interpolation switch, zoom-display selector, and draggable/resizable reference window with canvas/reference modes. See `docs-stage16b-view-menu.txt` for integration details and current viewport limitations.

### Stage 16C — Selection Area toolbar

Added the Selection Area toolbar button beside View Menu and its floating popover. The panel exposes clear/invert/cut/copy/paste/remove, signed expand/contract, and Replace/Add/Subtract modes. Selection-dependent actions reflect the live canvas mask state; Paste reflects clipboard availability. The toolbar delegates to the existing canvas selection-mask and floating-selection clipboard engine.

See `docs-stage16c-selection-area-toolbar.txt` for implementation details.

## Stage 16D – Stabilizer Toolbar
- Added a circular Stabilizer toolbar button immediately to the right of Selection Area, with active/open visual states.
- Added a floating Stabilizer popover with 0–10 smoothing, Realtime/After method selection, Force Fade, and start/end fade lengths.
- Added `StabilizerState`, `StabilizerButton`, `StabilizerPopover`, and typed stroke-processing hooks in `tools/StabilizerStrokeProcessor.kt`.
- Current canvas integration maps Realtime smoothing to the existing live brush filter and maps Force Fade lengths to the existing brush taper renderer. The new After-mode finalization helper is ready for the brush engine's pointer-up pipeline; that pipeline is not switched to After mode in this stage.


## Stage 16E — Shape Tool Toolbar

Adds the Shape Tool top-toolbar button and scrollable popover with the 11-shape selector, contextual Fill/Polygon/Rounded Rectangle settings, Smart Shape controls, state store, and typed canvas interaction hooks. Geometric preview and smart-shape classification remain canvas-engine integration points. See `docs-stage16e-shape-tool-toolbar.txt`.

## Stage 16F — Shape Tool Canvas Integration

The Shape Tool toolbar now drives live vector-shape gestures in `MemeCanvasView`. Shape
previews update during drawing, the selected geometry and contextual Fill/Polygon Sides/
Corner Radius settings are applied at commit, and Smart Shape can snap held freehand strokes
to supported geometric forms. Final shapes are committed as editable vector objects and are
included in the document's undo/redo snapshots. See `docs-stage16f-shape-tool-canvas-integration.txt`.

## Stage 16G — Ruler Tool
- Adds the top-toolbar Ruler button and dark floating ruler selector popover.
- Adds `RulerState`, draggable `RulerGuideOverlay`, guide locking/visibility, mirror phase, kaleidoscope divisions, and array rows/columns.
- Adds document-space `snapPointToRuler(point, state)` and `getMirroredPoints(point, state)` helpers. Straight, Circular, Elliptical, and Radial guides snap brush samples. Mirror and Kaleidoscope are connected to the raster brush commit pipeline in Stage 16H.


## Stage 16H — Mirror & Kaleidoscope Stroke Integration

- Connects Mirror and Kaleidoscope to live brush previews and final raster stroke commits.
- Mirror renders the source stroke plus one reflection across the configured axis, including Angle/Phase.
- Kaleidoscope renders rotational and reflected wedge copies for the configured 2–24 divisions.
- Live preview and final commit share the same document-space affine transforms.
- Symmetry is applied after brush dynamics and texture generation, before selection clipping and eraser compositing. Pressure, taper, opacity, jitter, stamps, texture, selection restrictions, alpha lock, eraser behavior, and the single undo checkpoint are preserved.
- The Mirror guide line and rotation handle follow Angle/Phase, and ruler handles map between screen and document coordinates at all zoom levels.
- `getMirroredPoints()` uses the same transform source as the raster renderer.

See `docs-stage16h-ruler-symmetry-integration.txt`.

### Stage 16I — Procedural Material Tool

Adds the far-right Material Tool toolbar button and modal browser. The built-in `MaterialGenerator` creates manga screentones (dot, line, cross-hatch, speed lines) and tileable color patterns (checkerboard, gingham, polka dots, hexagon grid, paper noise) without external image files. Material preview is shown live over the canvas with tile-size, rotation, and opacity controls. Confirm commits the result as a new raster layer with Undo support; Cancel removes the preview without changing the document. Device image import remains available.

### Stage 16K — Bottom Toolbar Tool Selector
- Added the second bottom-toolbar circular button with a dynamic selected-tool icon.
- Added the scrollable 3-column Tool Select drawer and all 15 requested tool entries.
- Selected tool tiles use a white background with dark icon/text; outside tap or Back closes the drawer.
- Tool choices route into the existing canvas tools and settings flows, while Brush/Eraser use the shared independent settings controller.

### Stage 16L — Tool / Brush Properties
The third bottom-toolbar button opens context-sensitive live properties for Brush, Eraser, Smudge, Blur, Bucket, Magic Wand, and other tools. Brush and eraser settings remain independent; the popup uses the active tool's values and closes on outside tap.

## Stage 16M — Color Swatch and Floating Color Window

The fourth bottom-toolbar button is now a live color swatch. Tap it to open the floating Color window with a hue-ring/SV selector, HSB/RGB sliders, old/new color previews, preset and saved palette swatches, and a one-shot Pick from Canvas eyedropper. The selected color is shared with brush, fill, vector drawing, and new text creation. Saved palette colors persist between launches.

### Stage 16N — Fullscreen View

Added the fifth bottom-toolbar control for fullscreen canvas viewing, plus a floating corner exit control. Entering fullscreen closes transient popovers, hides editor UI rows, and expands the canvas frame; exiting restores the previous row visibility and canvas margins. See `docs-stage16n-fullscreen-view.txt`.

## Stage 16O — Layer Toolbar Window

Adds the sixth bottom-toolbar Layer button after Fullscreen View, with a live layer count and floating layer manager. The window supports adding above the active layer, duplicating, merging down, clearing, deleting (while retaining at least one layer), opacity, blend mode, alpha lock, visibility, selection, thumbnails, and stack reordering.

## Stage 17A — Compose Editor UI Shell

The visible editor chrome now uses a state-driven Jetpack Compose shell (`EditorComposeShell.kt`) while the existing `MemeCanvasView` drawing engine remains hosted in the central canvas region through `AndroidView`. The shell defines `EditorUiState`, `EditorViewModel`, `LayerItem`, `TopToolbar`, `BottomToolbar`, `ExitFullscreenButton`, and modular popover content. See `docs-stage17a-compose-editor-ui-shell.txt` for integration and validation notes.

## Stage 17C — Architecture & Feature Integration Audit

Audited the Stage 17B source for real canvas wiring versus Compose-only state, lifecycle/state ownership, transform HUD hookup, layer identity/thumbnails, tool routing, project persistence, and test coverage. The audit found several important UI-only or unconnected controls; it records evidence, severity, and the recommended implementation order before further feature expansion.

See `docs-stage17c-architecture-integration-audit.md`. This stage is an audit/report deliverable, not a claim that the listed integration gaps have already been fixed.

## Stage 17D — Single Source of Truth & Canvas Event Bridge

Stage 17D moves the editor state holder onto AndroidX `ViewModel`, adds `CanvasEditorBridge` typed canvas events, gives document layers stable UUID identities, and makes the canvas authoritative for layer-stack updates. Color changes synchronize the Compose swatch and recent-color history. Unsupported tool routes no longer silently activate Brush. See `docs-stage17d-single-source-canvas-event-bridge.md` for details and verification limits.

## Stage 17E — Transform & Material Integration

See `docs-stage17e-transform-material-integration.md` for the canvas rotation bridge, transform properties integration, live material placement, imported-image placement, and verification notes.

## Stage 17F — Unified Undo / Redo History

Stage 17F consolidates document edits into a single chronological snapshot history. It records raster and vector edits, text/image/material layer insertion, transforms, layer structure and properties, folders, and filters. Undo/Redo labels are mirrored into Compose state. Continuous layer-opacity slider drags are grouped into one history transaction. Snapshot memory is bounded (20 entries / approximately 96 MiB), and allocation failure is handled without crashing the editor. See `docs-stage17f-unified-undo-redo.md` for coverage and exclusions.

## Stage 17G — Project Autosave & Crash Recovery

Stage 17G adds debounced internal `.ava` autosave, a temporary-file/rename commit, bounded pause-time flushing, and a startup Recover/Discard prompt. Recovery preserves editable raster/image layers, layer hierarchy, vector objects, transforms, stable layer IDs, repeat-transform settings, and key brush/tool settings. Manually saving or opening another project clears stale recovery data. Undo/redo stacks and transient UI/selection state are not persisted.
See `docs-stage17g-project-autosave-recovery.md` for implementation details and limitations.

## Stage 17H — Import, Export & File Management

The Back/Menu now provides editable `.ava` project save/open actions, photo import as a new layer, and PNG/transparent PNG/JPG export. Native project files are handled through Android's Storage Access Framework, while rendered images are saved to `Pictures/AVA`. JPG output is composited over white to handle transparency correctly. Project archive loading enforces archive, entry-count, per-entry, and total-uncompressed-size limits. See `docs-stage17h-import-export-file-management.txt` for scope and validation notes.


## Stage 17J — Bucket Fill Top Lineart Sampling
- Bucket Fill can sample visible layers above the active coloring layer as its flood-fill boundary.
- The Top Lineart option defaults on whenever an upper layer exists; turning it off restores the selected Current Layer / Specific Layer / Canvas reference behavior.
- Upper-layer sampling preserves folder visibility, opacity, blend and clipping behavior, and uses a white backing so transparent black ink is recognized as lineart.
- Bucket Fill creates one unified Undo snapshot before the fill gesture; continuous fills during one gesture share that snapshot.
- Alpha Lock is applied only to the active destination layer: it limits fill coverage to pixels already opaque there and preserves their alpha. Upper layers are sampled only and are never modified.
