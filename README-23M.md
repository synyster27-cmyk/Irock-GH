# AVA Stage 23M — Per-Layer Animation Effects & Preview

Stage 23M adds effect targeting by stable layer ID across editable animation-frame documents. Unlike Stage 23L's flattened-frame effects, these effects are applied to cloned layer bitmaps/properties before each frame is rendered, so unrelated layers are not composited into the effect input.

## Included

- **Per-layer effect assignment:** choose a layer from the current editable canvas and assign None, Object Trails, Motion Blur, Fade In or Fade Out.
- **Temporal layer trails:** composites previous snapshots of the same stable layer ID behind its current pixels, with adjustable strength and trail length.
- **Layer motion blur:** blends the previous frame's matching layer behind the current layer.
- **Layer opacity fades:** animates the selected layer's opacity across the animation duration.
- **Single-frame preview:** Preview renders the selected timeline frame using the pending layer-effect settings without changing the timeline's stored frame documents.
- **Export integration:** GIF and MP4 share the same pipeline. Editable document snapshots are cloned, per-layer effects are applied, keyframed transforms are rendered, then Stage 23L whole-frame effects are applied if enabled.
- **Non-destructive source frames:** the stored timeline documents are not modified; effects operate on export/preview clones.

## Use

1. Open Animation Timeline and select an editable frame/document.
2. Tap **Per-Layer FX**.
3. Choose the target layer, effect, strength and trail length.
4. Tap **Preview** to render the selected frame, or **Save** to persist the setting.
5. Export GIF or MP4 to render the effects across the animation.

Per-layer effect settings are stored in app preferences and keyed by stable layer ID. They are not currently embedded in `.avaanim` project files.

## Files

Added:
- `app/src/main/java/com/memelab/editor/AnimationLayerEffects.kt`
- `README-23M.md`

Updated:
- `app/src/main/java/com/memelab/editor/MainActivity.kt`

## Verification and limitations

- `AnimationLayerEffects.kt` compiled with Kotlin/JVM against lightweight Android graphics and AVA model stubs.
- ZIP integrity was checked after packaging.
- A full Android Gradle build and on-device test are not claimed because this patch archive does not contain the complete Android Studio project configuration, manifest, resources and all dependencies.
- Preview currently renders one selected frame in a dialog; it is not a continuously playing real-time preview.
- Effect targeting uses the frame document's raster/image layer bitmaps and opacity. Vector document objects and layer masks are not independently effect-targetable yet.
- Per-layer effect settings are app-local preferences, not serialized into `.avaanim` projects. If layers are recreated with new stable IDs, settings will need reassignment.
- Motion blur and trails use adjacent/preceding same-layer frame snapshots; this is a lightweight temporal composite, not a physically simulated blur or motion-vector effect.
