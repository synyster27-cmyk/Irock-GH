# AVA Stage 23I — Keyframes, Tweening & Motion Control

Stage 23I adds a persistent multi-layer keyframe model on top of the Stage 23H animation project.

## Implemented in this patch

- **Per-layer tracks:** tracks are keyed by the layer's stable ID, not its current stack position.
- **Animated properties:** X/Y position, independent X/Y scale, rotation and opacity.
- **Tween evaluation:** linear, ease-in, ease-out, ease-in-out and custom cubic timing curves; rotation interpolates over the shortest angular distance.
- **Motion paths:** cubic Bézier path evaluation between keyframes.
- **Keyframe operations:** add/update at a timestamp, delete, move, duplicate, copy and paste through the model API.
- **Layer keyframe editor:** the Animation Timeline has a `Layer Keyframes` action for the selected canvas layer. It records the current layer transform at the selected frame's timeline start, lists keyframes, moves a keyframe to the current playhead, changes easing and deletes keyframes.
- **Keyframed rendering:** the frame preview/playback and GIF/MP4 export evaluate layer tracks at each animation frame's timeline start, render the matching editable frame document with transforms applied, then composite the result. Audio remains synchronized because frame durations are preserved.
- **Render helper:** `AnimationKeyframeRenderer.renderLayer` is also available for rendering a standalone raster layer with an evaluated transform.
- **Project persistence:** `.avaanim` version 4 stores keyframe tracks in `animation.json`. Versions 1–3 remain accepted. The app passes its keyframe collection through save/open.
- **Timeline clock helpers:** frame-start time, total duration and time-to-frame lookup are available on `AnimationTimeline`.

## Integration files

Replace/add these files in the full Android Studio project:
- Replace `app/src/main/java/com/memelab/editor/MainActivity.kt`
- Replace `app/src/main/java/com/memelab/editor/AnimationProjectIO.kt`
- Replace `app/src/main/java/com/memelab/editor/AnimationTimeline.kt`
- Add `app/src/main/java/com/memelab/editor/AnimationKeyframes.kt`

The Stage 23H audio playback and MP4 audio export files are carried forward.

## Current boundary

- Tween values are sampled at the existing animation frame boundaries. The frame rate and duration of the original timeline are retained; this does not create additional sub-frame samples.
- Cubic motion paths and custom easing values are supported by the model API, but this patch does not include a visual Bézier path editor or custom easing-curve handles.
- The keyframe editor is a functional list/dialog workflow, not a full draggable multi-lane keyframe graph. Waveform-style keyframe lanes and direct drag handles are not included.
- Keyframes apply to raster/image layers identified by stable layer IDs. Vector-document objects are not independently keyed in this stage.
- Full Android Gradle build and device-level preview/export verification remain outstanding because the supplied source package omits Gradle/build files, manifest, resources and some dependencies.

## Verification

- `AnimationKeyframes.kt` compiled with lightweight Android graphics / `org.json` API stubs.
- A Kotlin smoke test passed for transform interpolation, shortest-angle rotation, opacity tweening, cubic Bézier path evaluation, and keyframe move/copy/paste/delete operations.
- The full Android Gradle build and on-device project save/open, preview and MP4 export were not run because the supplied source archive does not include Gradle wrapper/build files, manifest, resources or all project dependencies.

## Follow-on

Stage 23J adds built-in reusable motion presets on top of these keyframe tracks. See `README-23J.md`.
