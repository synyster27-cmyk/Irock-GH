# Stage 15K — Rendering Stability and Memory Stress

## Scope
Continues Stage 15J. This stage hardens renderer-owned bitmap retention under Android memory pressure. It does not change brush engines, document pixels, layer behavior, editor UI, or full-resolution export.

## Changes
- Added `RegionRendererMemoryStats` and `LayerTreeRenderer.memoryStats()` to report renderer-owned cached tile bytes/count, free tile bytes/count, pooled compositor bytes, and active compositor bytes. The snapshot does not retain bitmap references.
- Added a second tile-LRU guard of 128 entries alongside the existing 32 MiB byte ceiling. This bounds map/key overhead if unusual document dimensions produce many small edge tiles.
- Added `LayerTreeRenderer.trimMemory()`. It releases idle pooled compositor buffers and free tile buffers, then shrinks the completed tile LRU to 16 MiB, evicting least-recently-used tiles first.
- Connected `MainActivity.onTrimMemory()` at `TRIM_MEMORY_RUNNING_LOW` and `onLowMemory()` to the renderer trim operation.
- Active compositor surfaces are not recycled by `trimMemory()` while a render call may be using them. Existing 32 MiB tile cache, 2 MiB free tile pool, and 48 MiB compositor pool ceilings remain the normal-operation upper bounds.

## Memory boundaries
- Normal retained renderer pools: up to 32 MiB cached tiles + 2 MiB free tiles + 48 MiB idle compositor buffers.
- Tile count is additionally limited to 128.
- On Android low-memory notification: idle pools are released and cached tiles are reduced to at most 16 MiB.
- These figures exclude document/layer bitmaps, view-owned hardware frame buffers, decoded assets, JVM overhead, and active temporary render allocations. They are not a total app-RAM guarantee.

## Validation
- Source inspection confirms all tile LRU insertion paths enforce both byte and entry limits.
- Source inspection confirms Android low-memory callbacks invoke the trim routine.
- ZIP integrity and root layout are checked after packaging.
- Full Gradle build, runtime memory-pressure simulation, Android Canvas stress tests, and physical-device measurements are not available in this environment. No measured RAM reduction or crash-prevention claim is made.
