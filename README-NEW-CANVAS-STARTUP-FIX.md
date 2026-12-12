# Editor startup and New Canvas workflow

- Editor startup does not create a document or force a white artboard. The workspace remains the independent light-gray (or saved custom) backdrop.
- The Compose editor chrome remains present before a document exists, including the drawing tool dock and brush-size/opacity controls.
- The Back / Menu popover exposes **New Canvas…** immediately after **Add Photo**, before the PNG/JPG export actions.
- New Canvas presents the existing size presets, editable custom width/height fields, and White / Transparent / Light gray / Dark gray paper choices. Nothing is allocated until **Create Canvas** is pressed.
- The selected paper belongs to the artboard, not the workspace. Opaque paper colors are included in the rendered export; Transparent remains transparent.
- The canvas AndroidView frame is reset to match-parent layout parameters when hosted by Compose, avoiding the legacy zero-height weighted layout parameters.

Build note: this archive does not include a Gradle wrapper and no Gradle executable is available in the editing environment, so the Android build could not be run here.
