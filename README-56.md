# Stage 56 — Bézier Node and Handle Editing

- Freehand Vector Pen strokes with 3+ sampled points are converted to editable cubic Bézier segments using Catmull–Rom control-point conversion.
- Vector Select vertex-edit mode displays anchor nodes and Bézier control handles.
- Quadratic and cubic handles can be dragged independently; anchors remain separately editable.
- Handle hit-testing prioritizes handles before anchors, with a 20-document-pixel hit radius.
- Existing VectorCommand JSON serialization already stores Q/C control points, so saved vector paths retain their handles.
- Undo checkpoint is created once per drag gesture.

Build verification: not run; this source archive does not include `gradlew`.
