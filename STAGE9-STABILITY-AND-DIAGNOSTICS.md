# Stage 9 — Stability and Diagnostics

Based on the complete Stage 8 Release Readiness project.

## Persistent crash logging
- Added `AvaApplication` and registered it in the manifest.
- Installed a process-wide uncaught-exception handler that writes fatal thread name, timestamp, and stack trace to the app-private file `files/diagnostics/ava-crash.log`.
- The original Android/default uncaught handler is invoked afterward so Android retains normal crash behavior.
- Added bounded rotation to `ava-crash.previous.log`; the active log is capped around 1 MiB and the previous log around 512 KiB.
- Added `AvaDiagnostics.record()` for non-fatal failures in project I/O, atomic file operations, Gallery storage/repository, autosave, filters, selection-mask I/O, and selected canvas operations.
- Logs remain on-device. No network upload, document pixels, project contents, or credentials are recorded intentionally.

## Force-unwrap review
- Removed all 24 Kotlin `!!` force-unwrap occurrences found in the Stage 8 main source tree.
- Replaced them with nullable fallbacks, guarded values, or safe calls while preserving the existing operation paths.
- This is a source-level reduction in crash risk; it does not prove every surrounding state transition is correct.

## Silent error handling review
- Added diagnostic records to previously silent persistence, autosave, Gallery, filter, selection-mask, and selected rendering/canvas failure paths.
- Kept intentional fallbacks silent where the exception is expected user input (for example invalid color text) or normal lifecycle shutdown (Gallery activity closing).
- Kept existing return values, recovery fallbacks, and cleanup behavior; this stage does not turn recoverable errors into fatal errors.

## Validation and limitations
- Source scan: zero `!!` occurrences in `app/src/main/java`.
- Manifest XML and archive integrity checked.
- Android compilation, Robolectric tests, and device crash/relaunch testing were not run in this environment because the project ZIP has no Gradle wrapper and no local Gradle/Android SDK toolchain was available.
- To inspect logs in a development build, use Android Studio Logcat for `AvaDiagnostics`; the persistent files are in the app's private internal storage under `files/diagnostics/` and are removed if the app's data is cleared or the app is uninstalled.
- Crash logs can contain stack traces and exception messages. Treat them as diagnostic/private data if manually sharing them.
