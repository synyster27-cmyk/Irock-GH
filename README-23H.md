# AVA Stage 23H — Synchronized Audio Playback and MP4 Audio Export

Stage 23H extends the Stage 23G audio clips from editable project data into timeline playback and final MP4 sound output.

## Implemented

### Synchronized timeline preview
- Animation frame preview and audio clips share the same monotonic timeline position.
- Multiple clips can play simultaneously, including music, voice-over and sound effects.
- Clip timeline start, source trim-in/trim-out, volume and mute settings are applied during preview.
- Playback loops with the animation; clips that extend past the animation end are stopped at the loop boundary.
- Pause/resume retains the current audio timeline position and the remaining hold time of the current frame.
- Unsupported or unreadable media produces a playback error toast instead of silently pretending to play.

### MP4 audio mixing and export
- Video frames are encoded to H.264 as before.
- Each active audio clip is decoded through Android `MediaExtractor`/`MediaCodec`.
- Decoded audio is trimmed, resampled to 44.1 kHz stereo, placed at its timeline offset, volume-scaled, and mixed with overlapping clips.
- The mixed PCM stream is encoded to AAC-LC, then muxed with the H.264 video track into the final MP4 using `MediaMuxer`.
- Muted/zero-volume clips are excluded. Audio past the animation duration is clipped to the video timeline.
- If there are no active audio clips, the existing video-only export path is retained.
- Temporary decoded PCM, mixed PCM, intermediate AAC and video-only files are deleted after export.

### Project compatibility
- The existing `.avaanim` version 3 audio clip storage is unchanged.
- Existing version 1, 2 and 3 project loading remains handled by `AnimationProjectIO`; this stage does not change the archive schema.

## Integration files

Replace/add these files in the full Android Studio project:
- Replace `app/src/main/java/com/memelab/editor/MainActivity.kt`
- Replace `app/src/main/java/com/memelab/editor/AnimationMp4Encoder.kt`
- Add `app/src/main/java/com/memelab/editor/AnimationAudioPlayback.kt`
- Add `app/src/main/java/com/memelab/editor/AnimationAudioMp4Muxer.kt`

The other Stage 23G files are carried forward unchanged.

## Verification and limitations

- `AnimationAudioPlayback.kt`, `AnimationAudioTracks.kt` and `AnimationAudioMp4Muxer.kt` passed Kotlin compilation against lightweight Android API stubs.
- The source archive passed ZIP integrity validation.
- The uploaded source package does not contain Gradle wrapper/build files, `AndroidManifest.xml`, resources or the complete project dependencies. Therefore a full Android Gradle build could not be run.
- Actual Android-device media decoding, synchronized speaker playback, AAC encoding, and final MP4 playback were not run in this environment. These require device/emulator verification with representative MP3/AAC/M4A/WAV inputs and overlapping clips.
- Audio codec support depends on the Android device's installed media codecs. Audio export uses a 44.1 kHz stereo AAC-LC mix; multichannel source audio is downmixed to its first two channels.
- This stage does not add waveform drawing or draggable waveform handles; clip timing and trim controls remain in the Audio Tracks editor.
