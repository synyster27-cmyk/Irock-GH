# My Gallery reopen fix

Fixed `MemeCanvasView.loadEditableProject()` so a reopened `.ava` document chooses a valid raster backing bitmap from either a `PaintLayer` or an `ImageLayer` instead of requiring the first layer to be a `PaintLayer`.

This restores the canvas document anchor used by `onDraw()`, viewport scaling/offset, coordinate mapping, and composite rendering. The loader also clamps the restored active-layer index, clears transient stroke caches, resets the viewport, and rebuilds the selection mask after loading.

Build verification: not run because this source archive does not include `gradlew` or a Gradle wrapper directory, and no system Gradle installation is available in this environment. Verify using GitHub Actions.
