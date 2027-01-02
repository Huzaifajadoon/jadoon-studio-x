# Jadoon Studio X — source fixes applied

This patch is based on the supplied Kotlin source archive. It focuses on the visible UX issues from the earlier APK/screenshot audit and several related project-management defects.

## Implemented

- Added `WindowInsets.safeDrawing` padding at the app root so screen content and overlays stay clear of status/navigation bars on edge-to-edge Android versions.
- Simplified the Home header: removed the JA badge, command count, Offline Pro label and direct Commands shortcut.
- Made New Project the clear Home primary action; added separate Pick media and From a link actions.
- Removed backup/restore from the Home quick-action row.
- Added per-project menu actions: rename, duplicate, backup and delete.
- Added project cards with a visual ratio placeholder, ratio, clip count, duration and last-updated date.
- Added rename confirmation flow and persisted rename/duplicate operations.
- Changed the project creation dialog to a two-column aspect-ratio layout and removed frame-rate selection from project creation.
- Added Backup & Restore controls to Settings. Restored projects receive a fresh ID to avoid overwriting a project with the same backup ID.
- Grouped Commands, macros and external-control settings under a collapsed Advanced section.
- Wrapped export resolution/FPS choices so important options are not clipped on narrow screens.
- Raised shared chips, pill buttons and icon actions to minimum 48dp touch targets.
- Changed unnamed project creation to generate a distinct project name instead of `Untitled`.
- Extended project-list entries with duration and aspect ratio metadata for the improved Home cards.
- Added `build-debug.sh` for a one-command clean, unit-test and debug-APK build when Gradle or a wrapper is available.

## Validation status

- Source archive extracted and reviewed.
- Static source checks performed on changed Kotlin files; no Kotlin parser diagnostics (`expecting` / unexpected-token errors) were found in the attempted compiler pass.
- Android Gradle build and unit tests were **not run** in this environment because no Gradle installation, Gradle wrapper, Android SDK or network access was available.
- Device/emulator interaction, export, media import and restore workflows still require runtime QA.

## Build command

From the repository root, after Android Studio has synced the project and Gradle is configured:

```bash
./build-debug.sh
```

Expected APK output:

`app/build/outputs/apk/debug/app-debug.apk`

Do not treat this source patch as a signed release build. Review and run the test matrix on a real device before publishing.
