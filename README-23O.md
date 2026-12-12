# AVA Stage 23O — Advanced Per-Layer Mask Editor

Stage 23O extends Stage 23N's procedural layer masks with editable mask behavior controls and a preview/save workflow.

## Included

- **Per-layer mask editor:** choose the target layer and assign None, Object Trails, Motion Blur, Fade In/Out, Mask Wipe In, Mask Circle In, or Mask Wipe Out.
- **Mask feathering:** configurable edge softness from 0 to 128 document pixels, applied to the generated alpha matte before compositing.
- **Mask inversion:** reverses the matte so the complementary area is revealed.
- **Mask timing range:** set normalized start/end points for the animated mask interval. The mask progression is remapped into that interval.
- **Preview before save:** preview evaluates the selected animation frame using the pending settings without changing stored frame documents.
- **Persistent settings:** strength, trail length, feather radius, inversion and timing range are stored per stable layer ID in app preferences.
- **Export and timeline integration:** the existing Stage 23N per-layer pipeline continues to evaluate the saved settings for frame preview and GIF/MP4 export.
- **Non-destructive snapshots:** effects are applied to cloned frame documents; original editable animation documents are not directly modified.

## Use

1. Open Animation Timeline and choose **Mask Editor**.
2. Select a target layer and an effect/mask type.
3. Adjust strength, trail length, feather, mask start/end and inversion as needed.
4. Tap **Preview** to inspect the selected frame, then **Save** to persist the settings.
5. Play the timeline or export GIF/MP4 to evaluate the saved animation effects.

## Files

Updated:
- `app/src/main/java/com/memelab/editor/AnimationLayerEffects.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`

Added:
- `README-23O.md`

## Verification and limitations

- `AnimationLayerEffects.kt` compiled with Kotlin/JVM against lightweight Android graphics and AVA model stubs.
- ZIP integrity was checked after packaging.
- A full Android Gradle build and on-device test are not claimed because this patch archive does not include the complete Android Studio project configuration, manifest, resources and all dependencies.
- Masks remain procedural shapes (wipe/circle); freehand painted mask editing, independently authored mask-paint strokes, Bézier mask paths, and per-mask keyframe diamonds are not included yet.
- Feathering uses Android's bitmap mask-filter path and may be expensive on large frames; no GPU acceleration is included.
- Settings are app-local preferences keyed by stable layer ID and are not embedded in `.avaanim` project files.
