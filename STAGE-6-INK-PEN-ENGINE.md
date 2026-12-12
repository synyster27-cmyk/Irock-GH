# Stage 6 — Ink & Pen Engine

Built on the Stage 5 Watercolor Engine project.

## Implemented
- Added `InkEngine.kt` with five committed-stroke profiles: G-Pen, Mapping Pen, Dip Pen, Technical Pen, and Felt Tip.
- Resamples long segments into short document-space segments and varies width from captured touch pressure and speed.
- Finger-only input uses movement speed as a pressure surrogate; stylus input retains pressure response.
- G-Pen and Dip Pen have stronger width dynamics; Mapping Pen remains fine; Technical Pen is near-uniform; Felt Tip is broader.
- Uses direct Canvas segment rendering with no full-canvas temporary bitmap or pixel arrays inside the engine.
- Routed the five brush styles through InkEngine at stroke commit. Existing selector/settings layout is preserved; Felt Tip is included in Ink/Comic categories.

## Verification limits
- Source integration and archive integrity checks are performed for this stage.
- No full Android Gradle build or physical-device drawing/performance test is claimed. Engine-level syntax checks, where available, do not substitute for a full app build.
