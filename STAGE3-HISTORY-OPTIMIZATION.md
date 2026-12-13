# Stage 3 – History Optimization

Scope:
- Improve undo/redo reliability and memory efficiency.
- Preserve pixel-delta history for Brush, Smudge, Soften, Fill, and Healing/Clone.
- Keep history cleanup bounded and release bitmap snapshots when entries are discarded.
- Preserve chronological consistency across raster and structural document operations.

## Changes in this stage

1. **Atomic full-snapshot undo/redo:** a full-document restore now first captures the current document on the opposite history stack. If that checkpoint cannot be created (including memory pressure), the requested history entry is returned to its original stack and the document is left unchanged. Previously the restore continued even when the opposite checkpoint failed, which could silently destroy the ability to redo/undo.
2. **Atomic pixel-delta undo/redo:** the current rectangle is captured for the opposite stack before applying the stored rectangle. If that allocation fails, the document and source history entry remain unchanged. Previously the pixel change could be applied even when the opposite delta could not be allocated, silently losing the reverse operation.
3. **Delta validation:** invalid, recycled, zero-sized, or out-of-bounds delta targets are rejected without consuming the history entry.
4. **Existing bounded history policy retained:** the existing entry and byte limits and snapshot disposal routines remain in place; this stage does not replace the renderer, brush engine, or tool algorithms.

## Preserved

- Realistic brush rendering, pressure, taper, texture, and stroke generation.
- Smudge, Soften, Fill, and Healing/Clone pixel algorithms.
- Layer tree, masks, vectors, transforms, selection, Gallery, project format, and Stage 1/Stage 2 changes.

## Validation status

- Source-level patch applied to the Stage 2 complete project.
- ZIP integrity and archive structure are checked after packaging.
- Android compilation and device-level undo/redo stress testing are not performed in this environment.
- This is a targeted reliability improvement, not a complete conversion of all history entries to compressed/tiled deltas. Stroke backup still takes a temporary full active-layer copy before computing the compact changed rectangle; that remains a separate optimization requiring careful profiling.

## Follow-up implementation – compact delta storage and atomic selection restore

5. **Adaptive lossless delta storage:** changed-rectangle history now attempts PNG compression and retains the compressed byte array only when it is smaller than the raw ARGB bitmap. Noisy/poorly-compressible brush regions stay as raw bitmaps, avoiding larger compressed payloads. Undo/redo decodes compressed deltas only when needed and releases the temporary decoded bitmap after applying it.
6. **Atomic selection restoration:** full-snapshot undo/redo now prepares the restored selection-mask copy before replacing live layers. If that allocation fails, the source history entry is returned and the live document is not partially replaced.

Validation for this follow-up remains source/archive-level only; Android compilation and device stress testing are still required. PNG storage is lossless, so pixel values are not altered.
