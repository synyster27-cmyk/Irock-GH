# AVA Stage 23L — Advanced Animation Visual Effects

Stage 23L adds export-time visual effects to the existing frame-based animation workspace. Effects are applied to independent export snapshots, leaving the editable frame documents and the saved `.avaanim` project data unchanged.

## Included effects

- **Temporal motion blur:** composites adjacent frames around the current frame with adjustable contribution to simulate movement blur.
- **Object trails:** composites a configurable number of preceding frames with decaying opacity, then draws the current frame on top.
- **Animated reveal masks:** left-to-right wipe, circular reveal and diagonal reveal. Reveal progress follows the cumulative animation frame duration.
- **Effect controls:** select an effect, set strength and choose trail length from the Animation Timeline workspace.
- **Export integration:** effects are applied to the common keyframed export snapshot path, so both GIF and MP4 exports use the selected effect. Audio muxing continues through the existing MP4 path.
- **Non-destructive settings:** selected effect and parameters persist in app SharedPreferences; they are not embedded into `.avaanim` and do not change editable source frames.

## Use

1. Open Animation Timeline.
2. Tap **Visual Effects**.
3. Choose an effect and adjust strength. For Object trails, adjust trail length.
4. Export GIF or MP4. Choose **None** to return to unmodified output.

## Files

Added:
- `app/src/main/java/com/memelab/editor/AnimationVisualEffects.kt`
- `README-23L.md`

Replaced:
- `app/src/main/java/com/memelab/editor/MainActivity.kt` (adds Visual Effects controls and applies effects to the shared GIF/MP4 export snapshot path)

## Verification and limitations

- `AnimationVisualEffects.kt` compiled with Kotlin/JVM against lightweight Android graphics and timeline stubs.
- ZIP integrity and archive entry checks passed.
- A complete Android Gradle build and device testing are not claimed: this source patch archive does not include the full Android Studio project configuration, manifest, resources or all dependencies.
- Motion blur and trails operate on whole-frame composites, not isolated per-layer object segmentation. Reveal masks affect the whole flattened frame. Per-object/per-layer effect targeting, live preview, mask keyframes and GPU acceleration remain future work.
