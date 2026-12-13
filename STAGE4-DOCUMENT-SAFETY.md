# Stage 4 — Document Safety

Scope: strengthen saving, recovery, and file replacement without changing drawing, brush, layer, or project-format behavior.

## Implemented

1. **Durable atomic project writes**
   - `AvaProjectIO` writes to a sibling `.writing` file.
   - The ZIP is finished and flushed, then the file descriptor is synced before publication.
   - The completed file is published with same-directory atomic rename through `android.system.Os.rename` (API 21+, compatible with minSdk 23).
   - The previous destination is never deleted as a fallback. A failed publication leaves the old destination intact.
   - Gallery save validates the completed archive structure and CRCs before replacing the primary file.

2. **Gallery project last-known-good backup**
   - Before replacing an existing Gallery `.ava`, the current file is copied to a temporary backup, synced, then atomically published as `<id>.ava.bak`.
   - The new project replaces the primary file atomically.
   - If the primary project is missing or cannot be loaded, Gallery Edit tries the backup and marks the recovered document as unsaved so it can be saved back.
   - Project deletion also removes backup and temporary backup files.

3. **Crash-safe autosave publication**
   - Recovery archives replace prior recovery files atomically; the old recovery is never deleted before the new checkpoint is ready.
   - The recovery timestamp marker is written and synced through a temporary file.
   - The recovery archive itself is authoritative, so a crash between archive publication and marker publication does not hide a valid checkpoint.

4. **Gallery metadata and thumbnail replacement**
   - Gallery index writes are synced and atomically published.
   - The previous valid index is preserved through its own temporary backup.
   - Thumbnail updates no longer delete the old thumbnail before publishing the new one.

## Preserved

- `.ava` format version and JSON schema.
- Existing layer, folder, mask, vector, and tool-settings serialization.
- Existing autosave debounce and per-project recovery locations.
- Brush, pressure, taper, texture, Smudge, Soften, Fill, and rendering algorithms.
- Gallery New/Edit workflow and transparent-canvas behavior.

## Validation limits

- ZIP archive integrity and source-level checks are performed for this deliverable.
- Android compilation, forced process-kill testing, storage-full testing, and real-device recovery tests have not been run.
- The project has no Gradle wrapper in the supplied baseline; do not treat this ZIP as build-verified.
