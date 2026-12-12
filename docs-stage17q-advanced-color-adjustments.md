# Stage 17Q — Advanced Color Adjustments

Added a separate **Adjust** action to the Tools panel; the existing blur/filter tool remains unchanged.

## Controls
- Brightness
- Contrast
- Saturation
- Hue
- Exposure
- Temperature (cool/warm)
- Tint (green/magenta)
- Vibrance

## Behavior
- Uses a downscaled preview (maximum 640 px on the longest edge) for interactive slider updates.
- Cancel discards the preview without changing the layer.
- Reset returns every adjustment to zero.
- Apply recalculates from the original full-resolution layer bitmap and commits through `MemeCanvasView.applyRasterFilter`, preserving the existing undo path.
- Pixel alpha is preserved.
- Requires an unlocked active raster layer; vector and folder layers are not supported by this raster adjustment workflow.

## Verification
ZIP integrity is checked. Android Gradle build and physical-device behavior have not been verified in this environment.
