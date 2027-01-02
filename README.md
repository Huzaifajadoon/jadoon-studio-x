# Jadoon Studio X

Pure native Android video editor built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Media3 1.6.1** (`compileSdk`/`targetSdk 35`, `minSdk 26`, JVM 17, zero WebView).

## Architecture

Everything—buttons, gestures, command palette, macros, AI agents, deep links, and broadcasts—flows through a single execution funnel:

```
UI / Gestures / Palette / Agents / Broadcasts
        └── StudioViewModel.execute()
                └── core/Engine.execute()  (pure Kotlin, zero Android imports)
                        ├── Undo/Redo stack + beginBatch()/endBatch()
                        ├── Macro recording (portable, UUID-stripped, verified ok)
                        ├── Global track.locked enforcement
                        └── EngineHost (Media3 preview, Transformer export, storage)
```

- **`core/`** — Pure Kotlin, Android-free engine, models, parser, 108-command `CommandRegistry` (69 `editable = true` mutating commands — single source of truth), typo fallback (`TypoCorrector`), catalogs, and SRT codec.
- **`media/`** — Media3 `ExoPlayer` live preview with real-time PCM DSP (`LiveAudioDspProcessor`), hardware MP4 export via `Transformer` (`ExportManager`), single-source-of-truth `ClipAudioProcessor`, custom GLSL `VideoFxShader`, `OverlayBitmaps` (16 vector shapes + styled text/masks), and `SfxSynth`.
- **`agents/`** — 14 local deterministic agent brains, remote LLM provider presets (Ollama/LM Studio/OpenAI/Anthropic/Gemini/etc.) with remote JSON override support, specialist media API tab routing (`VIDEO_AI` providers excluded from `Providers.chat`), and permission-gated `Crew` plans.
- **`ui/`** — Purple-Glass Compose studio, batched multi-touch `StageView`, marker & magnetic-snap `TimelineView`, keyboard-driven `CommandPalette` (Tab autocomplete, ↑/↓ history, inline stdout/stderr), and diff-aware `CommandBlocksView`.
- **`data/`** — `ProjectStore`, `ProjectBackup` (`.jdx.zip`), `MacroStoreImpl`, `SettingsStore`, and Keystore-backed `KeyVault`.

## Build & Test

```bash
# Run JVM unit tests
gradle :app:testDebugUnitTest --no-daemon

# Build debug APK
gradle :app:assembleDebug --no-daemon
# Build signed release APK (when keystore env vars are set)
gradle :app:assembleRelease --no-daemon

```

GitHub Actions (`.github/workflows/build-apk.yml`) runs `:app:testDebugUnitTest` and `:app:assembleDebug` on every push to `main`, and automatically builds/uploads a signed release APK when `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` secrets are configured. R8 keep rules live in `app/proguard-rules.pro`.

## Security Hardening

- Cleartext HTTP traffic is blocked globally via `res/xml/network_security_config.xml` and allowed only for loopback (`127.0.0.1` / `localhost`) local LLM servers.
- `android:allowBackup="false"` prevents plaintext preference/data leakage into cloud backups.
- `CommandReceiver` is protected by signature permission `com.jadoonstudio.x.permission.RUN_COMMANDS`.
- `jadoonx://run?cmd=...` deep links require explicit opt-in via `SettingsStore.externalControlEnabled` (default `false`).

## Command & Agent Quick Reference

- Open the **Command Palette** (`Ctrl+K` / terminal icon) to search all **108 commands** or switch to natural-language mode.
- Common commands: `project.new`, `project.ratio ratio=9:16`, `clip.add kind=text text="Title" dur=3000`, `clip.split at=2000`, `clip.split_all`, `clip.trim_left`, `clip.layer_up`/`clip.layer_down`, `audio.preset`, `audio.isolate mode=voice`, `audio.eq`, `audio.duck`, `audio.normalize`, `sfx.add preset=whoosh-tight`, `marker.add`, `timeline.snap on=true`, `timeline.beats bpm=120`.
- See [ROADMAP.md](ROADMAP.md) for upcoming parity features.

## Build and test the debug APK

After opening the project in Android Studio and completing Gradle sync, run this from the repository root:

```bash
./build-debug.sh
```

The script runs the unit-test task and builds the debug APK. Output:

`app/build/outputs/apk/debug/app-debug.apk`

On Windows PowerShell, run the equivalent Gradle tasks from the project root:

```powershell
gradle --no-daemon clean testDebugUnitTest assembleDebug
```

If `gradle` is not on PATH, use the Gradle wrapper generated/configured by Android Studio (`.\\gradlew.bat --no-daemon clean testDebugUnitTest assembleDebug`).
