# Transform panel: compact sliders + visible Perspective/Mesh handles

- IbisTransformPanel: sliders are about 20% shorter (smaller buttons, tighter rows), Repeat/Interpolation/Target rows are tighter,
  tabs have a blue underline on the active tab, and the Perspective/Mesh hint text says what to drag.
- MemeCanvasView: Perspective corner dots and Mesh grid dots were a fixed size in document pixels, so they were tiny when the canvas
  was fitted smaller than the document. They are now sized in dp (zoom independent). The grab zones are finger-sized
  (28dp perspective, 24dp mesh) and keep the grab offset so the dot no longer jumps under the finger.
- Perspective Form builds a 4-point matrix (Matrix.setPolyToPoly), so moving a corner sideways slants the drawing. Mesh Form uses drawBitmapMesh.
Not compiled or device-tested here.

## Thin sliders
Transform panel sliders now use Studio.styleSeekBarThin (3dp track, 14dp thumb; res/drawable/studio_seek_track_thin.xml and
studio_seek_thumb_thin.xml). Rows are 24dp tall with 24dp -/+ buttons, and the grabber/sheet padding is slimmer.
Other panels still on Studio.styleSeekBar (7dp track, 22dp thumb): ToolPropertiesPopup.slider, ColorWindowPopover, ShapeToolPopover,
SelectionAreaPopover, LayerWindowPopover, MainActivity. Switch them by calling styleSeekBarThin instead.
