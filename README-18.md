# Stage 18 - Canvas Navigation & Rotation

Based on Stage 17V. Replace the same four Kotlin files in the complete Android project:
- `app/src/main/java/com/memelab/editor/EditorComposeShell.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/CanvasEditorBridge.kt` (unchanged; included for continuity)
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`

## Added
- Two-finger twist rotates the canvas view while pinching and panning remain available.
- Rotation is view-only; document pixels, layers, text and vector objects are not transformed.
- Rotation angle normalizes to -180..180 degrees.
- Rotation snaps to 0/90/180/-90 when released within 2.5 degrees of a cardinal angle.
- View menu controls: rotate by -15 degrees, rotate by +15 degrees, reset rotation, and reset zoom/pan/rotation.
- Grid and ruler overlay views follow the canvas rotation.
- Touch coordinates are inverse-transformed so drawing, selection and canvas interaction continue to target the correct document pixels while rotated.
- Reset viewport and new-canvas creation reset view rotation.

## Gesture behavior
- Pinch: zoom in/out, anchored under the gesture midpoint.
- Two-finger twist: rotate around the gesture midpoint.
- Two-finger drag: pan.
- Two-finger quick tap: undo; three-finger quick tap: redo (retained from 17V).
- Stylus/palm contacts do not initiate viewport navigation (retained from 17V).

## Important source limitation
This ZIP is a source snapshot, not a complete Android Studio project. It does not contain Gradle files, resources, manifests, or the implementations of every referenced helper/overlay class. Consequently, a full Gradle build and device verification cannot be performed from this archive alone. Integrate these four files into the complete project and test on-device before release.
