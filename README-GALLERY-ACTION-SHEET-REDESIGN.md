# Gallery Artwork Action Sheet Redesign

Updated the long-press artwork menu in `GalleryActivity.kt`.

- Replaced the stock Android `AlertDialog` item list with a custom rounded action sheet.
- Added clear Edit, Rename, Duplicate, and Delete rows with compact drawn icons, secondary descriptions, and a close control.
- Kept all existing action handlers and behavior; Delete still opens its confirmation dialog.
- The action sheet is presented from the bottom and dims the Gallery behind it.

No Gallery storage, project loading, saving, selection, or editor behavior was changed.

Build/device verification was not run in this environment.
