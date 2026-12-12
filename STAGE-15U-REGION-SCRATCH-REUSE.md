# Stage 15U — Region Scratch Surface Reuse

## Scope

This stage continues from Stage 15T and changes only the region-rendering implementation in `LayerTree.kt` plus this note.

## Changes

1. Added a region-only opacity-copy helper that reuses a renderer-owned `Paint` and `Canvas`. It preserves the same source bitmap, alpha calculation, and source-over bitmap draw used by the previous region helper. The full-frame `copyWithOpacity` path is unchanged.
2. In the region alpha-coverage pass, adjustment nodes still contribute transparent coverage and still participate in mask, clipping-base, and opacity handling. Instead of acquiring and releasing a separate transparent bitmap for every adjustment node, one transparent scratch bitmap is acquired lazily per sibling-stack alpha pass, cleared before each adjustment node, and released when that pass finishes.
3. Serialized direct `renderRegion` calls with the renderer monitor. This protects the shared region scratch Paint/Canvas objects; cached viewport rendering already uses the same monitor.

## Semantics preserved

- Adjustment nodes remain in their original order and retain their existing alpha-coverage behavior.
- Nested folders still get their own alpha-coverage recursion and scratch lifetime.
- Layer masks, clipping-to-below, opacity, folder behavior, and blend-mode compositing are not bypassed.
- Full-frame rendering/export code is unchanged.

## Validation and limitations

Source-level checks verify that region opacity copies use the reusable scratch objects, adjustment coverage reuses and clears its scratch bitmap, and the scratch bitmap is released in a `finally` block. ZIP integrity and archive layout are checked.

A full Gradle/Android build, Android Canvas pixel-equivalence run, and on-device performance test were not available in this environment. This is an allocation-reduction change; no measured speed or memory improvement is claimed.
