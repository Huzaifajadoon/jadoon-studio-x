# Jadoon Studio X — Engineering Roadmap

Current baseline: **Media3 `1.6.1`**, **108 commands / 69 editable**, GitHub Actions CI & Debug APK build green.

## Completed (Phases 1–6 + Batches 7–9)
- **Phase 1 — Hardening & Fixes:** 69 editable commands flagged via `CommandRegistry.editableVerbs()`, strict `resolveClip()`, macro UUID stripping + real-UUID test, GitHub Actions `env.HAS_KEYSTORE` fix, `clip.speed` text updated to `0.1–8.0x`.
- **Phase 2 — Preview ↔ Export Parity:** Shared `overlayTransitionEnvelope()`, `flipH`/`flipV` on overlays, custom `.ttf`/`.otf` fonts in `StageView`, updated `fxKey` triggers, track-ordered PiP lane packing in `ExportManager`.
- **Phase 3 — Timeline Performance & UX:** Vertical track scrolling with pinned ruler, viewport culling, precomputed `snapEdges`, async `MediaProbe.durationMs`, `LruCache` filmstrips, SHA-256 waveform cache names, pinned `HH:MM:SS:FF` SMPTE timecode badge.
- **Phase 4 — Engine Memory & Playback:** `HistoryDelta` undo/redo (120 steps, no-op suppression), 60 ms scrub / 180 ms play drift thresholds, IO warmup for upcoming video clips.
- **Phase 5 — Pro Captions & Audio:** WebVTT (`toVtt`), word-level SRT (`toWordLevelSrt`), YouTube chapters (`formatYouTubeChapters` + `chapters.export`), and `audio.normalize` loudness presets.
- **Phase 6 — Hot-Update Schema & Docs:** `RemoteManifest` schema (`data/RemoteManifest.kt`) + synced `README.md` and `ROADMAP.md`.
- **Batch 7 — Gestures & Live Manifest:** Vertical drag-between-tracks and draggable keyframe diamonds in `TimelineView.kt`, plus `RemoteManifest.fetchOrCached()` with offline disk cache.
- **Batch 8 — Scrub Proxy & Offline Loudness:** Optional `Clip.proxyUri` with proxy-preferred preview in `PreviewController.kt`, plus `AudioLoudness.kt` offline 16-bit PCM loudness analyzer.
- **Batch 9 — Google Fonts & Bézier Speed Ramps:** On-demand `FontCatalog.kt` `.ttf` downloader and `BezierSpeed.kt` cubic Bézier `SpeedProvider` presets.

## Hardware / Cloud-Only Items Remaining
- True 3D perspective OpenGL quad shader for `tiltX`/`tiltY` export (currently 2D skew approximation).
- Multi-decoder live PiP video preview & optical-flow slow-motion interpolation.
- Wiring UI pickers/buttons for `FontCatalog`, `BezierSpeed`, `AudioLoudness`, `RemoteManifest`, and async polling for specialist AI APIs (requires real API keys to test live).
