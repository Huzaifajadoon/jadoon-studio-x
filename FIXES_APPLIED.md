# Jadoon Studio X — Source Fixes Applied

This patch updates the actual Kotlin source files from `jadoon-studio-x-main.zip` to resolve the confirmed audit bugs and hardening defects.

## Applied Source Fixes

### UI & Layout (P1, P2)
- **P1 — Edge-to-edge / status bar overlap**: Added `enableEdgeToEdge()` in `MainActivity.kt` and `windowInsetsPadding(WindowInsets.safeDrawing)` on the root `Box` in `ui/AppRoot.kt`.
- **P2 — Nested controls in Export dialog**: Closed the frame-rate `forEach` loop and `Row` immediately after the FPS chips in `ui/ExportDialog.kt` so File name, Bitrate, and Range render once (with horizontal scroll on Bitrate chips).

### Engine, Track Locking & Timeline Integrity (P4, P5, 6.3, T1–T3, T8)
- **P4 / T8 — Cross-type track move restriction**: Enforced `target.isAudio == (clip.kind == ClipKind.AUDIO)` in `EngineClips.kt` (`clip.add`, `clip.move`), `EngineMisc.kt` (`import.media`), `EngineAgents.kt` (`captions.import`, `captions.script`), and filtered vertical drag targets in `ui/TimelineView.kt`.
- **P5 — Consistent track-lock enforcement**: Added missing lock validation to `clip.duplicate`, `clip.move` (destination), `clip.add`, `clip.extract_audio`, `clip.ungroup`, `track.delete`, `import.media`, `captions.shift`, `captions.style`, `captions.import`, `captions.script`, `audio.duck`, `audio.normalize`, and `sfx.add`.
- **6.3 — Linked group movement**: Moving a grouped clip now shifts all clips sharing `groupId` by the same delta in one atomic undo step (blocked cleanly if any group member sits on a locked track).
- **T1–T3 — Safe ripple behavior**: Removed forced `timeline.ripple` on media/URL import (`StudioViewModel.kt`, `HubScreen.kt`, `StudioScreen.kt`). Updated `timeline.ripple` to respect locked tracks, process each video track independently (with optional `track=` filter), and shift grouped audio/overlays together.

### Persistence, Backup & Import Safety (P6–P8, R4, R5)
- **P6 — Prevent restore overwrite**: `ProjectBackup.restoreFromStream()` now assigns a fresh UUID by default (`assignFreshId = true`).
- **P7 — Missing media manifest awareness**: `RestoredBundle` now parses and returns `mediaManifest`, and `HubScreen.kt` warns the user when restored references require local access.
- **P8 — ZIP bomb / path traversal / UI-thread protection**: Rewrote `ProjectBackup.kt` with streaming `ZipInputStream` extraction, entry count cap (500), per-entry cap (50 MB), total decompressed cap (250 MB), duplicate-entry rejection, and `..`/absolute-path rejection. Moved Backup & Restore I/O in `HubScreen.kt` onto `Dispatchers.IO`.
- **R4 — Suppress untouched blank autosaves**: `StudioViewModel.kt` no longer autosaves an empty untouched `Untitled` project on startup; `refreshProjects()` now runs on `Dispatchers.IO`.
- **R5 — Atomic project writes**: `ProjectStore.save()` flushes and `fd.sync()`s to `.tmp`, keeps a `.bak` copy before replacement, restores `.bak` if fallback copy fails, and exposes `recoverProject(id)`.
- **URL import limits**: `UrlImporter.kt` now enforces a 500 MB max download cap (both header and live byte counter) and a 50 MB free-storage check via `StatFs`.

### Rendering & Agent Surface (T5, T6, Command Registry, Broadcast Feedback)
- **T5 / T6 — Frame PNG export**: `FrameGrab.kt` now skips hidden video tracks and mirrors overlay `flipH`/`flipV` scaling.
- **Command count sync**: Updated `README.md` and `EngineExtra.kt` docs from `107` to the verified **108** unique commands in `CommandRegistry`.
- **Structured broadcast feedback**: `CommandReceiver.kt` now records rejected lines with reasons (`parse_error` / `unknown_command:<verb>`) and returns a JSON report via ordered-broadcast `resultData`.

### Tests Added
- Added 4 regression tests in `HardeningFixesTest.kt` covering cross-type `clip.move`, locked-track blocking across creation/bulk commands, grouped movement, and lock-safe ripple.

## Honest Remaining Items (Not Faked)
- **Gradle build & unit test execution**: This environment does not have Gradle, Android SDK, or `kotlinc`, so you should run `./build-debug.sh` or push to GitHub Actions to confirm compilation and unit tests pass.
- **Still requiring deeper runtime/Media3 work & device QA**:
  - P3: Full multi-layer live PiP video preview compositor (multiple simultaneous hardware decoders need device testing).
  - 6.1 / 6.2: Full animation preset & Bézier speed-ramp curves wired end-to-end through Media3 preview/export shaders and `SpeedProvider`.
  - R1 / T7: Exceeding `MAX_AUDIO_PLAYERS = 8` in live preview (currently logs warning and prioritizes selected/loudest clips).
  - Remote authenticated HTTP/WebSocket agent API (requires foreground service lifecycle & Keystore auth design decisions).
  - Full Liquid Glass UI redesign & Compose instrumentation tests.
