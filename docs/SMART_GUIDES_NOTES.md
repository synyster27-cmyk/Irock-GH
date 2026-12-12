# Smart guides (layer transform snapping, angle pill)

Works for every photo, shape and text layer you move, pinch-rotate or rotate with the handle.

## What it does
- **Angle pill**: floating badge above the layer while it is rotated: `0°`, `+15°`, `-15°` (whole degrees, clockwise
  positive). Stays 500 ms after you lift your fingers, then fades. Falls back to top-centre of the canvas when
  there is no room above the layer.
- **Rotation snap**: within +-2° of 0, +-45, +-90, +-135, 180 the angle locks, the pill turns yellow and the phone
  gives a haptic tick (`CLOCK_TICK`). Angles are stored normalised to (-180, 180].
- **Centre snap**: layer centre within 10 dp (on screen, at any zoom) of the canvas centre locks to it and shows a
  solid cyan line.
- **Edge / margin guides**: layer edges snap to safe margins (4% of the canvas short side) and to other layers'
  edges; centres snap to other layers' centres. Shown as dashed yellow lines (all aligned guides at once).
- Pill and guides are drawn in `onDraw` only, so **they never appear in exports**.

## Turning it on/off
Layers panel header: the new guides icon next to the smart-lock button. Dimmed = off. The choice is saved between
launches (default on). Off means layers move and rotate freely and nothing is drawn.

## Code layout
- `ui/TransformGuides.kt` - all snap math, pill and guide drawing. Knows nothing about layers: it is fed numbers
  (angles, a centre and half extents, other layers' boxes) and returns adjusted values. New layer types only need
  a bounding box passed in.
- `MemeCanvasView.kt` - `applyTransformGuides(...)` is the single hook, called from the six move/rotate update sites
  (image and text: pinch, drag, rotate handle); `guideBox()` supplies each layer's rotated bounds.
- `MainActivity.kt` - toggle button and saved setting. `res/drawable/ic_guides.xml` - icon.

## The math
- Rotated bounding box of a w x h layer at angle t: `hw' = |w/2 cos t| + |h/2 sin t|`, `hh' = |w/2 sin t| + |h/2 cos t|`.
- Rotation snap: `nearest = round(angle / 45) * 45`; snap if `|angle - nearest| <= 2`.
- Position snap threshold in canvas pixels: `10 dp * density / zoom`, so it feels the same at any zoom. Per axis the
  closest of (left, centre, right) vs targets wins; canvas centre wins ties.
- Snapping and the pill only engage once a layer has actually been turned more than 1° in the gesture, so a pure
  pinch-zoom never nudges a slightly tilted layer.

## Not covered / worth knowing
- Resizing with the corner handle does not snap. Hand-mode and other tools are unchanged.
- Not compiled or run on a device here. The snap and bounding-box math was verified with a Python port against
  brute-force calculations (rotation wraparound, thresholds, zoom, tie-breaks, 20,000 random bounding boxes).

## Accidental +1 / -1 degree
- Layers: a twist smaller than 1° is ignored (the layer keeps its starting angle), so a jittery pinch or a light touch
  leaves no stray tilt. Past 1° the 2° snap takes over, so easing back near a snap angle lands exactly on it.
- Straighten dial (Crop): the touch-slop distance no longer counts as movement (a light touch used to jump about 1°),
  and the magnetic zone around 0° is +-0.5°.

## Layers drifting tilted on the main canvas

Two causes, two fixes:

1. **Pinch twist lock** (`TransformGuides.pinchTwist`, `PINCH_TWIST_LOCK_DEG = 6f`). Two fingers never stay parallel, so every
   pinch-zoom used to twist the layer a few degrees. The first 6 degrees of twist are now ignored; past that the layer follows
   your fingers, easing in from the edge of the lock so nothing jumps. Only active when Smart Guides is ON (the toggle in the
   Layers header). Turn it off to get the old free twist. To make it stricter/looser change the constant (e.g. 10f / 3f).
2. **Level to 0 degrees** button in the Layers panel, under Opacity. The row shows the selected layer's tilt ("Tilt +3°") and the
   button sets it to exactly 0 (one undo step). Hidden for paint layers; does nothing on locked layers.

The tilt readout also refreshes after each drag or pinch ends.

## Keep proportions (photos can't get fat/thin)

Layers panel, under Opacity/Tilt, shown for photo layers only:
- **Keep proportions: ON/OFF** (saved, default ON). ON: the corner resize handle scales the photo evenly (one factor from the
  finger's distance to the photo centre, applied to both axes). OFF: the corner handle stretches width and height separately,
  as before. Shapes always resize freely. Pinch was already even-scale.
- **Reset stretch**: restores natural proportions on a photo that was already stretched (keeps its overall size, one undo step).

Update: Keep proportions and Reset stretch now cover photos, shapes (heart etc.) and text layers. Shapes keep their starting
width:height while the corner handle is dragged (finger projected onto the diagonal, opposite corner stays fixed); text scales
by distance from its centre.
