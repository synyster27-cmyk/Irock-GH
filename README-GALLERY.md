# My Gallery (ibis Paint X style start screen)

The app now opens on **My Gallery**. Tap an artwork to keep editing it, tap **＋** to start a new canvas.

- **Long-press** an artwork: Open / Rename / Duplicate / Delete.
- **Select** (top right): tick several artworks, then Duplicate or Delete them together.
- **Back to Gallery** (editor menu) or the phone's Back button saves the artwork and its thumbnail automatically.
  Projects are also saved whenever the app goes to the background.
- **New Canvas…** inside the editor saves the current artwork and opens the new canvas as a separate artwork.

## Files
- `GalleryActivity.kt` – the gallery screen (launcher activity).
- `GalleryStore.kt` – storage: `files/ava_gallery/index.json`, `<id>.ava`, `<id>.png` thumbnail. Private app storage, no permissions, not part of the APK.
- `MainActivity.kt` – opens a project by id (`GalleryStore.EXTRA_ID`), saves through a temp file so a failed save never destroys the old version.
  Crash-recovery copies and selection sessions are per project.
- `MemeCanvasView.kt` – paper (white / transparent / texture) is now stored inside the `.ava`, so artworks reopen as they were.
- `AndroidManifest.xml` – GalleryActivity is the launcher; MainActivity is internal.
