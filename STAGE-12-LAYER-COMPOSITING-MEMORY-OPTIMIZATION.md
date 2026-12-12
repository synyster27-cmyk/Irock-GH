# Stage 12 — Layer Compositing Memory Optimization

Continued from Stage 11.

## Changes

- Replaced the layer compositor's per-dimension pool of up to 12 full-resolution ARGB bitmaps with a bounded pool: at most two per size and no more than 48 MiB of retained pooled bitmap allocations globally.
- Pooled byte accounting is updated on acquire/release and reset when the renderer cache is cleared. Buffers beyond the cap are recycled rather than retained.
- Reworked adjustment-layer rendering so each adjustment uses one document-sized pixel array for transformation, opacity blending, and optional mask blending. The previous implementation held separate before/after arrays and allocated another full-size array inside the adjustment routine.
- Reuses one HSV scratch array for hue/saturation processing instead of allocating one for every pixel.
- Preserved editable adjustment nodes, masks, layer folders, clipping, and blend-mode composition behavior.

## Memory context

A 3000 × 3000 ARGB_8888 bitmap is approximately 34.3 MiB. The old pool limit of 12 could retain up to approximately 411 MiB for a single document size. The new global idle-pool cap is 48 MiB, normally allowing one 3000 × 3000 buffer to remain cached.

Adjustment processing now avoids the previous three full-document IntArray allocations. When an adjustment mask is present, one additional array is used to read the mask.

## Verification and limitations

- `LayerTree.kt` compiled with `kotlinc` against minimal Android graphics and project-model stubs. This checks Kotlin syntax and the edited API shape only.
- ZIP integrity and archive layout are checked after packaging.
- No full Android Gradle build was run; no Gradle wrapper/system Gradle and Android SDK are available in this environment.
- No physical-device test was run. Pixel output, folder edge cases, and memory behavior still require app/device validation.
