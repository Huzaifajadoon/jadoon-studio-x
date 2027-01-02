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

- **`core/`** — Pure Kotlin, Android-free engine, models, parser, 99-command `CommandRegistry` (64 `EDITABLE` mutating commands), typo fallback (`TypoCorrector`), catalogs, and SRT codec.
- **`media/`** — Media3 `ExoPlayer` live preview with real-time PCM DSP (`LiveAudioDspProcessor`), hardware MP4 export via `Transformer` (`ExportManager`), single-source-of-truth `ClipAudioProcessor`, custom GLSL `VideoFxShader`, `OverlayBitmaps` (16 vector shapes + styled text/masks), and `SfxSynth`.
- **`agents/`** — 14 local deterministic agent brains, remote LLM provider presets (Ollama/LM Studio/OpenAI/Anthropic/Gemini/etc.), specialist media API tab routing (`VIDEO_AI` providers excluded from `Providers.chat`), and permission-gated `Crew` plans.
- **`ui/`** — Purple-Glass Compose studio, batched multi-touch `StageView`, marker & magnetic-snap `TimelineView`, keyboard-driven `CommandPalette` (Tab autocomplete, ↑/↓ history, inline stdout/stderr), and diff-aware `CommandBlocksView`.
- **`data/`** — `ProjectStore`, `ProjectBackup` (`.jdx.zip`), `MacroStoreImpl`, `SettingsStore`, and Keystore-backed `KeyVault`.

## Build & Test

```bash
# Run JVM unit tests
gradle :app:testDebugUnitTest --no-daemon

# Build debug APK
gradle :app:assembleDebug --no-daemon
```

GitHub Actions (`.github/workflows/build-apk.yml`) runs both `:app:testDebugUnitTest` and `:app:assembleDebug` on every push to `main`.

## Security Hardening

- Cleartext HTTP traffic is blocked globally via `res/xml/network_security_config.xml` and allowed only for loopback (`127.0.0.1` / `localhost`) local LLM servers.
- `android:allowBackup="false"` prevents plaintext preference/data leakage into cloud backups.
- `CommandReceiver` is protected by signature permission `com.jadoonstudio.x.permission.RUN_COMMANDS`.
- `jadoonx://run?cmd=...` deep links require explicit opt-in via `SettingsStore.externalControlEnabled` (default `false`).

## Command & Agent Quick Reference

- Open the **Command Palette** (`Ctrl+K` / terminal icon) to search all **99 commands** or switch to natural-language mode.
- Common commands: `project.new`, `project.ratio ratio=9:16`, `clip.add kind=text text="Title" dur=3000`, `clip.split at=2000`, `clip.split_all`, `clip.trim_left`, `clip.layer_up`/`clip.layer_down`, `audio.preset`, `audio.isolate mode=voice`, `audio.eq`, `audio.duck`, `audio.normalize`, `sfx.add preset=whoosh-tight`, `marker.add`, `timeline.snap on=true`, `timeline.beats bpm=120`.
- See [ROADMAP.md](ROADMAP.md) for upcoming parity features.
