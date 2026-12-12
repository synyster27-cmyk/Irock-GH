# AVA Stage 23N — Animated Layer Masks & Frame-by-Frame Preview

Stage 23N extends Stage 23M with procedural animated alpha masks and applies per-layer effects while the animation timeline preview advances, not only during export or a one-off still preview.

## Included

- **Layer mask reveal — wipe:** a selected raster/image layer reveals from left to right over the animation duration.
- **Layer mask reveal — circle:** a selected layer reveals outward from the center.
- **Layer mask wipe out:** a selected layer is progressively erased from left to right.
- **Frame-by-frame effect preview:** selecting or playing an editable animation frame evaluates the stored per-layer effect settings against cloned frame documents, then renders the selected frame with keyframed transforms.
- **Export parity:** the same per-layer effect engine is used for GIF/MP4 export and preview rendering.
- **Non-destructive:** masks are generated on cloned animation snapshots; original frame documents and layer pixels are not modified.

## Use

1. Open Animation Timeline and select **Per-Layer FX**.
2. Choose a layer and one of the mask effects: **Mask wipe in**, **Mask circle in**, or **Mask wipe out**.
3. Save the setting, then use Preview or Play in the animation timeline.
4. Export GIF or MP4; the same frame-time mask progression is rendered.

## Implementation notes

- Animated masks are procedural alpha mattes evaluated from cumulative frame duration. They are applied to the selected layer's cloned raster pixels.
- Existing trails, motion blur and opacity fades remain available.
- Per-layer settings remain app-local preferences keyed by stable layer ID, as in Stage 23M; they are not serialized into `.avaanim` files yet.
- The timeline preview renders each frame on demand. It is frame-by-frame preview, not a GPU-accelerated continuous compositor; high-resolution projects or many layers may show preview lag.
- The current mask shapes are wipe and center-out circle. Editable hand-painted mask keyframes, feather controls, vector-object masks and GPU acceleration are not included.

## Files

Updated:
- `app/src/main/java/com/memelab/editor/AnimationLayerEffects.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`

## Verification

- ZIP archive integrity checked after packaging.
- Full Android Gradle build and on-device performance testing are not claimed because this source patch does not include the complete Android Studio project configuration, manifest, resources and all dependencies.
