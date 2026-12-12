# Stage 17G — Project Autosave & Crash Recovery

## Implemented
- Debounced internal `.ava` autosave after document history changes (1.8 seconds after the latest change).
- Deep document snapshots are copied on the UI thread; ZIP/PNG serialization runs on a dedicated single-thread worker.
- Autosave is written to a temporary file and committed by rename so an interrupted write does not overwrite the last complete recovery archive.
- `Activity.onPause()` cancels the debounce and attempts a bounded immediate flush.
- Startup offers **Recover** or **Discard** when a pending recovery marker and valid-sized recovery archive are present.
- Recovery restores the editable layer stack, active layer, hierarchy, vector document, transforms, tool settings, and stable layer IDs.
- Explicit Back to Gallery discard removes the recovery copy.
- Successful manual `.ava` save or opening a different project clears stale recovery data.
- Project format version 2 stores stable layer IDs and repeat-transform settings while remaining compatible with version 1 archives.
- Brush color, brush/eraser sizes and settings, active canvas tool, brush style, stabilizer, stamp settings, and existing Soften settings are included in project tool settings.

## Files
- `ProjectAutosaveManager.kt` — debounce, worker, atomic commit, pending marker, recovery lifecycle.
- `AvaProjectIO.kt` — snapshot serialization and version-2 layer metadata.
- `MemeCanvasView.kt` — deep document snapshot creation and session tool settings.
- `MainActivity.kt` — change scheduling, pause flush, startup recovery prompt, manual-save cleanup.

## Important limitations
- Undo/redo history stacks are not serialized; the recovered document opens with a fresh history stack.
- Reference images, open popovers, transient selection UI, and in-progress gestures are not part of the project recovery archive.
- A process kill that bypasses `onPause()` relies on the last completed debounced autosave. The atomic file commit protects the previous completed recovery copy.
- Very large multi-layer documents can require substantial temporary memory while a deep snapshot is made. The snapshot path cleans up partial copies if creation fails.
- The bounded pause flush may time out on unusually large documents; the worker continues its current write, but Android process termination can still interrupt it.

## Validation
- ZIP structure and source-level checks are run for this delivery.
- A full Gradle/Android build and on-device crash/recovery test require an Android SDK and device; they are not claimed here.
