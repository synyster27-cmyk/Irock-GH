# Stage 8 — Release Readiness

## Implemented

- Incremented `versionCode` from 1 to 2 and `versionName` from 1.0 to 1.1.0.
- Enabled R8 code minification and resource shrinking for the release build only.
- Added `app/proguard-rules.pro` as the project's narrow, app-specific R8 rules file. No speculative broad keep rules or warning suppressions were added.
- Added optional release signing driven entirely by environment variables. No keystore, alias, or password is committed.
- Disabled Android automatic app-data backup (`android:allowBackup="false"`) because Ava project files and recovery data can be large and are managed by Ava's own project/recovery system. This does not disable Ava's local autosave/recovery implementation.

## Release signing configuration

Provide all four environment variables before building a signed release:

- `AVA_RELEASE_STORE_FILE` — path to the release keystore available to the build machine.
- `AVA_RELEASE_STORE_PASSWORD` — keystore password.
- `AVA_RELEASE_KEY_ALIAS` — key alias.
- `AVA_RELEASE_KEY_PASSWORD` — key password.

If any variable is absent, `assembleRelease` remains unsigned. This is intentional: it avoids committing secrets or accidentally using a debug signing key. Store these values in Codemagic's protected environment variables / secure file storage, not in source code or this ZIP. Keep a secure backup of the keystore; losing it can prevent publishing updates under the same app identity.

## Dependency audit — not removed

The app module declares:

- `com.microsoft.onnxruntime:onnxruntime-android:1.20.0`
- `com.google.mlkit:text-recognition:16.0.1`

A source-wide search of the supplied Stage 7 ZIP found no direct Kotlin/XML references to ONNX Runtime APIs or ML Kit Text Recognition APIs. The ZIP also contains no `.onnx`, `.ort`, `.tflite`, or ML Kit task/model asset files. This is evidence that these dependencies are currently unreferenced in the inspected source tree, not proof that no dynamically loaded, generated, or externally supplied integration uses them. Therefore Stage 8 deliberately leaves both dependencies in place. Remove them only after confirming the intended object-removal/OCR features and checking the complete runtime paths.

## Backup behavior

`allowBackup=false` opts the app out of Android's automatic app-data backup/restore. Ava's own local `.ava` files, `.ava.bak` files, and recovery checkpoints are not deleted or changed by this manifest setting. Moving projects between devices will need to use an explicit export/transfer method.

## Verification limits

- Static inspection and ZIP integrity checks can verify the configuration files.
- A release build, R8 execution, APK size comparison, install test, and signed-update test still need to run in Codemagic or another Android build environment.
- Before Play publication, confirm the current Play target API requirement and raise `compileSdk`/`targetSdk` only after compatibility testing. Stage 8 intentionally does not change SDK levels.
- Before enabling a signed release workflow in Codemagic, configure the four protected signing values and securely provide the keystore file.
