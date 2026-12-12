# Stage 9 — Advanced Smudge Engine: reliability and memory lifecycle

## Starting point
Continued from `Ava-Stage-8-Airbrush-Engine.zip`. The project already contained a real pixel-pickup smudge implementation (`SmudgeStroker`): it carries premultiplied RGBA samples, deposits them through a hardness mask, and reloads pigment from the layer. Stage 9 does not replace that with blur or pretend the underlying engine was missing.

## Changes
- Added a per-gesture `dispose()` lifecycle hook to `PixelStroker`.
- `SmudgeStroker.dispose()` clears its carried-pigment float buffer and releases reusable pixel scratch arrays for garbage collection after the gesture.
- On finger-up/cancel, the canvas now drains queued smudge/soften worker operations and flushes the latest coalesced pointer sample before alpha-lock processing and history commit. This prevents a late worker mutation from racing the saved undo state or the next gesture.
- Interrupted document replacement disposes the current stroker before dropping its reference.
- Existing UI, smudge settings, pixel-pickup algorithm, texture options, and brush cursor behavior are preserved.

## Memory notes
- No extra full-canvas bitmap was introduced.
- The carried-pigment buffer remains bounded by the configured brush diameter (smudge size is capped at 200 view pixels in the existing settings model).
- Temporary scratch arrays are reused during a gesture and released after it.
- The engine still edits the active layer bitmap in place; normal editor history remains responsible for undo.

## Verification limits
- ZIP integrity and archive layout are checked after packaging.
- No Android SDK/Gradle wrapper is present in this environment, so a full Android build and on-device 4 GB RAM/performance test are not claimed.
