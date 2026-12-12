# Stabilizer: ibis-style string

- Realtime: the pen is tied to the finger by a string (0..64 dp, level^1.5). The pen only moves when the string is tight,
  straight toward the finger. Time-independent, so it feels the same on every phone. "Fast strokes" shortens the string up to 50%.
- Lift: the pen is eased the rest of the way to the exact lift point (no more strokes ending short).
- After: arc-length Gaussian smoothing over the finished stroke (sigma = half the string length), same point count/pressure.
Files: tools/BrushStabilizationEngine.kt, tools/StabilizerStrokeProcessor.kt, MemeCanvasView.kt (appendBrushInputSample, ACTION_UP, finalizeAfterStrokeSmoothing).
Tuning: MAX_STRING_DP in BrushStabilizationEngine (default 64).

## Fix: ink invisible until finger lift
The live-stroke dirty rect (MemeCanvasView ACTION_MOVE -> invalidateBrushSegment) was built only from the raw finger
positions. The stabilized pen trails the finger by up to the string length (64dp, larger in document units when zoomed
out), so the new ink was outside the redrawn area and only appeared on lift when the whole view repainted.
The dirty rect now also covers every stabilized pen point added during the event (brushMovePointStart).
Not compiled or device-tested here.
