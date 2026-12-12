# Stage 15W — Opaque Clip-Coverage Reuse

## Scope

This stage continues from Stage 15V and changes only region/tile rendering internals in `LayerTree.kt`. It reduces temporary tile-sized bitmap copies used to preserve the clipping coverage of fully opaque nodes.

## Changes

- In the region color-render path, a fully opaque pass-through folder can transfer its already-rendered coverage bitmap directly into `clipBase` instead of copying it.
- In the normal region sibling path, a fully opaque, non-clipped node can retain its current bitmap as `clipBase`. The compositing operation reads that bitmap and does not modify it, so the bitmap can safely serve both purposes.
- In region alpha-coverage rendering, fully opaque leaf/folder coverage can likewise become `clipBase` after it is drawn into the output. Shared adjustment-coverage scratch is deliberately excluded from ownership transfer.
- Non-opaque nodes still use `copyWithOpacityRegion`, preserving the existing opacity-adjusted clipping coverage.
- Ownership is transferred explicitly; the per-node cleanup skips retained surfaces, and the existing sibling-stack cleanup releases the final `clipBase`.

## Preserved behavior

No changes were made to brush input, drawing tools, UI, layer ordering, adjustment processing, mask mapping, blend-mode selection, full-frame export, or the tile cache policy. The optimization applies only when opacity is at least 1.0; partially opaque nodes keep the prior copy path.

## Validation and limitations

Source-level checks verify both ownership-transfer paths, the adjustment-scratch exclusion, and balanced cleanup scopes. ZIP integrity and archive layout are checked after packaging. This environment does not provide the Android SDK/Gradle build environment, so a full Android compile, Android Canvas pixel-equivalence test, and physical-device performance test are not claimed. The reduction in temporary copies is established by the source change; runtime speed and memory gains remain to be measured on-device.
