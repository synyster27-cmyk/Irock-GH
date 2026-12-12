# AVA Stage 23G — Animation Audio Tracks

Stage 23G adds an editable audio-track layer to the frame animation workspace and extends the `.avaanim` project archive to preserve audio media and clip settings.

## Included

- Import one audio file at a time through Android's document picker (`audio/*`). Imported media is copied into AVA's private app storage; the original provider URI is not required after import.
- Up to four overlapping audio clips per animation.
- Per-clip timeline start offset, source trim-in and trim-out, volume (0–100%), and mute toggle.
- Remove clips and their owned media files.
- `.avaanim` version 3 stores audio media plus clip metadata alongside frame images and editable per-frame AVA documents.
- Backward compatibility: version 1 flattened and version 2 layered animation projects remain readable. Version 3 projects without audio tracks are also supported.
- Audio archive entries are allowlisted, size-limited, and checked for missing/unreferenced entries. Individual audio files are limited to 64 MiB; source duration is limited to 60 minutes; total archive remains capped at 256 MiB.

## Current workflow

1. Open Animation Timeline.
2. Tap **Import Audio** and choose a supported audio file.
3. Tap **Audio Tracks** and select a clip to edit its start position, trim range, volume, mute state, or remove it.
4. Save as `.avaanim`; reopen the project to restore its audio clips and settings; extracted media is placed in AVA private app storage.

## Not included yet

- Audio waveform rendering and draggable clip handles.
- Synchronized audio monitoring during timeline playback.
- Audio mixing/muxing into MP4 export. Stage 23G preserves and edits audio clip metadata/media in the project, but the existing MP4 export remains video-only. These are separate follow-up tasks and are not represented as completed.
- Multiple audio formats depend on the Android device's media decoder support.

## Integration files

Replace these files in the complete Android Studio project:
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/AnimationProjectIO.kt`
- Add `app/src/main/java/com/memelab/editor/AnimationAudioTracks.kt`

This remains a partial source snapshot. It does not include Gradle wrapper/build files, manifest/resources, or all supporting classes from the full app.

## Verification performed

- `AnimationAudioTracks.kt` compiled with the installed Kotlin compiler.
- Structural brace-balance checks passed for the edited Kotlin source files.
- Source inspection confirmed version 1/2/3 load paths and the audio archive entry allowlist.
- ZIP integrity checked after packaging.
- A full Android Gradle build, Android document-picker/media-decoder test, actual audio archive round-trip, synchronized playback, and MP4 audio export were not run. The partial source snapshot lacks the full project/build environment.
