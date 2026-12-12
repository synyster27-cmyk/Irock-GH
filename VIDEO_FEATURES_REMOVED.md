# Video / animation feature separation

This photo-editor build has had its integrated video/animation workspace removed. The following were removed from the main app source:

- Animation timeline toolbar button and callback.
- Frame capture/import/duplicate/reorder/delete and frame-duration/FPS controls.
- Onion-skin drawing overlays and their canvas APIs.
- Editable animation-frame document snapshots and keyframed offscreen rendering hooks.
- Layer keyframe, motion preset/editor, visual-effect, mask-effect and audio-track UI.
- GIF and MP4 export paths and animation project save/open flows.
- Animation-only Kotlin source files, encoders, muxer, playback and project serialization.

The normal photo editor, still-image import/export, editable AVA projects, canvas layer system, and general UI transition animations remain. General Android UI animations are not video-editing features.

The extracted animation/video source is in the separate `MemeLab-Video-Studio-Source.zip` bundle. That bundle is a source extraction with host-integration fragments; it is not yet a standalone buildable Android app because several APIs are coupled to the original editor's canvas and layer model.

## Animation Timeline removal audit

Verified in this source package on 2026-12-08:

- No Animation Timeline dialog implementation or title string exists under `app/src/main`.
- No animation/video toolbar button or click callback exists in `MainActivity.kt`; the far-right top-toolbar button is Material Tool.
- No GIF/MP4 export, frame capture, audio-track, `.avaanim`, or timeline entry points remain in app Kotlin/XML source.
- No animation/video-only Kotlin source files remain in the app source tree.
- No video/animation-specific Gradle dependencies were found.

Historical README files may still mention earlier animation stages; they are documentation only and are not compiled into the app.

**Important:** If the installed app still opens the Animation Timeline dialog, it is running an older APK or was built from a different checkout. Build and install this source package to replace that older app build.
