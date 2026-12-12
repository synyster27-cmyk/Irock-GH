# Gallery workflow: remove legacy recovery prompt

## Change
Removed the startup call that displayed the legacy “Recover unsaved project?” dialog, along with the dialog function and its one-shot UI state, from `MainActivity.kt`.

## Preserved
- Gallery New/Edit project opening.
- Automatic Gallery project saving and thumbnail updates.
- The existing internal recovery snapshot scheduling/flush and cleanup hooks. These do not display a Recover/Discard dialog.
- Previous mutable-bitmap decoding and view-owned render-buffer reopening fixes.
- New-layer/brush-commit document-change notifications from the Gallery persistence fix.

## Scope
This removes the user-facing recovery/discard notification. It does not delete the internal recovery manager or change Gallery serialization, thumbnail generation, or project format.

## Verification
Source-level checks only. Android Gradle compilation and device testing have not been performed in this environment.
