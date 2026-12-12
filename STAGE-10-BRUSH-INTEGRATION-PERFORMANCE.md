# Stage 10 — Brush Integration & Performance

## Scope
Continues from Stage 9. This stage targets the shared brush-stroke commit path without moving tools, changing brush settings, or redesigning the selector UI.

## Change
- Reuses the existing in-progress `strokeBitmap` for the final high-quality stroke render.
- Clears the disposable preview pixels and redraws the final stroke from the recorded input samples.
- Removes the second full-canvas ARGB bitmap allocation and its recycle/replace cycle.

## Why this matters
A 3000 × 3000 ARGB_8888 bitmap occupies approximately 34.3 MiB (about 36 MB decimal). The previous commit path allocated another full-size bitmap while the original stroke bitmap and artwork layer were already resident. Reusing the existing buffer avoids that additional full-canvas allocation during normal brush commits.

## Preserved behavior
- Existing brush-family dispatch and brush selector remain unchanged.
- Existing pressure, speed, taper, texture, natural-media, symmetry, selection-mask, eraser, and history commit stages remain in their existing order.
- No new toolbar controls or tool relocation.

## Verification and limitations
- Source-level checks confirm the commit path clears and reuses the existing stroke bitmap rather than creating a second full-size bitmap.
- Archive integrity and packaging are checked separately.
- A full Android/Gradle build and device benchmark were not available in this environment. This stage does not claim a measured FPS or RAM improvement on the Nokia 3.4.
- Other full-canvas processing paths (for example optional natural-media and selection-mask passes) remain and are candidates for later targeted optimization.
