# Stage 6 — Automated Testing

## Goal
Catch deterministic regressions before producing a debug APK. The CI entry point runs the local JVM test task first and only invokes APK assembly if every test passes. The Gradle `assembleDebug` and `assembleRelease` tasks are also wired to depend on `testDebugUnitTest`, so direct debug and release APK builds are gated as well.

## Test framework
- JUnit 4.13.2 for repeatable assertions.
- Robolectric 4.14.1 for Android framework behavior in local JVM tests; these tests do not require a connected phone or emulator.
- Android resources are enabled for unit tests through the Android Gradle Plugin test options.

## Regression coverage added

The suite currently contains 16 JUnit tests across four groups.

### Atomic project file replacement
- Same-directory replacement publishes the new file and consumes the temporary source.
- Empty temporary files are rejected without damaging the existing destination.
- Cross-directory replacement is rejected without moving either file.
- File sync succeeds for a regular file.

### `.ava` archive validation
- Accepts a structurally valid project archive with referenced layer and nested mask entries.
- Rejects missing layer images and missing nested masks.
- Rejects unsupported versions, wrong project formats, empty files, and non-ZIP files.

### Gallery metadata lifecycle
- Create and rename update the Gallery index.
- Delete removes the primary project, backup, and thumbnail.
- Empty delete requests leave existing entries unchanged.

### Bucket Fill behavior
- Closed-outline flood fill, grow and shrink, and out-of-bounds seed handling.
- Gap recognition.
- Alpha-lock alpha preservation and eraser protection.
- Fill-under preserves existing foreground pixels.

## CI gate
`scripts/ci-build-debug.sh` runs:
1. `:app:testDebugUnitTest`
2. `:app:assembleDebug` only if step 1 succeeds.

`codemagic.yaml` defines a workflow that invokes this script and collects the APK, HTML test report, and XML test results. In Codemagic, use the repository YAML workflow named **Ava - Regression Tests then Debug APK**. If continuing with a manually configured workflow, use `bash scripts/ci-build-debug.sh` as the single build script so APK assembly cannot run before tests pass.

The script uses `./gradlew` when present, otherwise a system `gradle` executable. This project baseline does not include the Gradle wrapper; the supplied Codemagic workflow downloads Gradle 8.9, verifies its SHA-256 checksum, and runs the script. The script fails clearly rather than silently skipping tests if Gradle is unavailable.

## Scope and limitations
- Tests are deterministic unit/regression tests, not full UI or device instrumentation tests.
- They do not simulate process death, low-storage conditions, stylus hardware, GPU rendering, or long-running memory pressure.
- No production drawing, rendering, brush, layer, project schema, or Gallery behavior code was changed in this stage.
- The existing standalone `test/Stage5CTest.kt` harness is retained unchanged; the new tests are integrated into the standard Gradle test task.

## Validation status
Source and ZIP structure can be checked in this environment, but Android Gradle compilation and execution of Robolectric tests require Gradle, Android SDK, and dependency resolution. Do not treat the tests as passed until Codemagic reports a successful `:app:testDebugUnitTest` task.
