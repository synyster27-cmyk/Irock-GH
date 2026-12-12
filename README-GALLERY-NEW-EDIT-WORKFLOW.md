# Gallery New / Edit workflow

- `＋` starts a new project and launches the editor with `gallery_project_mode=new`.
- Tapping an artwork thumbnail selects it; it does not launch the editor.
- The Gallery `Edit` button (or long-press > Edit) launches with `gallery_project_mode=edit`.
- MainActivity treats New and Edit as separate paths: New creates a fresh canvas; Edit requires and restores the existing `.ava` file. An older intent without a mode is handled compatibly by checking whether the project file exists.

The Gallery workflow change does not prove the existing crash is fixed. No Gradle wrapper is included in this source archive, and no Android runtime / Logcat crash trace is available here, so compilation and device reopening still need verification.
