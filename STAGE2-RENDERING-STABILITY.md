# Stage 2 — Rendering Stability (initial pass)

Scope: improve worker/rendering reliability and concurrency without changing the brush engine, brush appearance, pressure response, taper, texture, or drawing algorithms.

## Changes in this pass

- Made Smudge/Soften worker creation synchronized so the executor cannot be initialized twice if callers arrive concurrently.
- Added a document-pixel read/write lock: the canvas compositor takes a read lock while rendering layer pixels, and Smudge/Soften worker stamps take the write lock. This prevents a frame from reading the active bitmap in the middle of a worker mutation.
- Removed the rejected-executor fallback that ran pixel-processing work inline on the calling thread (potentially the UI thread). Rejection is now logged rather than risking a long UI freeze.
- Strengthened the worker drain barrier: after queued work completes, it also applies the newest coalesced pointer sample. This prevents the final Smudge/Soften movement from being omitted at save/reset/undo boundaries.
- Drain Smudge/Soften work before creating a new document or replacing the current document, preventing queued worker writes from racing bitmap recycling; the old stroker is disposed after the drain on new-document creation.

## Intentionally unchanged

- Realistic brush engine and brush rendering.
- Smudge/Soften pixel algorithms and their settings.
- Canvas compositor, tile renderer, layer model, history format, Gallery, and project format.

## Validation status

- Source-level edits reviewed and targeted changes checked.
- ZIP integrity checked after packaging.
- Android compilation, device runtime tests, and stress tests have not been run in this environment.
- This is an initial Stage 2 reliability pass, not a claim that all renderer concurrency risks have been eliminated.
