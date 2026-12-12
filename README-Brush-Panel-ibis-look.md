# Fixava — Brush panel restored to the ibisPaint look

Changes (all in `MainActivity.showBrushLibrary()`):
- Thickness / Opacity sliders: title left, value right, round black `−` / `+` buttons, thick 8dp rounded track
  (blue fill for Thickness, checkerboard-to-black fade for Opacity) and a large 30dp white round handle.
- The thin-slider pass no longer applies here. The global `AppUiNativeTheme.apply` tinting of SeekBars and
  clickable backgrounds is stripped again after it runs, so the brush panel keeps its own colors.
- Basic / Custom / Online is a white-outlined pill; search is a black circle; row `+` and `›` are outlined circles.
- `Studio.styleSeekBar` and every other panel's slider are unchanged.

Not compiled or device-tested (no Android SDK / Gradle here). Build with the GitHub Actions workflow.

## Update — ibisPaint sliders everywhere
- Native sliders (`studio_seek_track.xml`, `studio_seek_thumb.xml`, used by `Studio.styleSeekBar` and the StudioSeekBar style):
  7dp rounded track with blue fill, 22dp white round handle.
- Compose sliders (`IbisSlider`, `CompactSelectionSlider`): same track/handle; quick sliders under the canvas show the
  value on the left (thickness with one decimal, like ibis) with larger black round −/+ buttons.
- `AppUiNativeTheme` no longer re-tints SeekBars.
- Not changed: the small animation-timeline sliders (compact on purpose) and color-specific sliders keep their gradient
  tracks (they get the new big handle).
