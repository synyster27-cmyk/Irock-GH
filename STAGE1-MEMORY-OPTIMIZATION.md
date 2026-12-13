# Ava Stage 1 — Memory Optimization

Baseline: Ava-Ibis-Shape-Panel-Match-v17-clean.zip

## Changes

- Added one shared heap-headroom check for optional full-document preview caches.
- Applied the check to the brush stack preview cache and the below-layer preview cache.
- Preserved the existing uncached/live rendering fallback when the cache is skipped.
- Added a warning log if brush preview cache allocation still fails with OutOfMemoryError.

## Deliberately unchanged

- The active brush stroke bitmap: it is used by the current brush preview and commit pipeline; removing or regionizing it safely requires a separate coordinate/renderer change.
- Smudge, Soften, Healing/Clone pixel algorithms and their snapshots.
- Undo/redo, autosave, recovery, layer persistence, Gallery, canvas dimensions and export.

## Validation

- Source diff reviewed; only MemeCanvasView.kt is modified in the application source.
- ZIP integrity check passed after packaging.
- Android compilation and device/runtime profiling have not been performed in this environment. Do not treat this patch as build-verified until built and tested.
