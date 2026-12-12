# Stage 17J — Bucket Fill Top Lineart Sampling

## Behavior
- Added `fillReferToUpperLayer`. Its default is computed as `true` when the active layer has at least one layer above it, otherwise `false`. A user toggle overrides that default.
- When enabled and an upper layer exists, the bucket samples only visible layers above the active layer. The active coloring layer and all lower layers are excluded from boundary detection.
- The upper-layer composite retains the layer tree's folder visibility, opacity, blend and clipping behavior. It is rendered over white so transparent black ink is treated as black-on-white lineart by the existing RGB flood-fill boundary logic.
- When disabled, the existing Current Layer / Specific Layer / Canvas sampling selection is used.

## Undo
- The existing pointer-down history checkpoint is explicitly labeled `Bucket Fill`. It is pushed once before the fill operation. Continuous fills during the same drag gesture reuse that one snapshot; move events do not create additional snapshots.

## Alpha Lock
- Alpha Lock is captured from the active destination layer before filling. Its alpha mask is combined with selection coverage, so only already-opaque pixels on that active layer are eligible.
- `BucketFill.paint(... preserveAlpha = true)` preserves the active layer's original alpha. Upper lineart is only sampled and is never painted into or altered.

## Validation
- Source inspection confirms the bucket pointer-down path snapshots before invoking fill, and continuous fill reuses the gesture snapshot.
- ZIP integrity and Kotlin parser screening are performed for this package. Full Android build and physical-device testing are not available in this environment.
