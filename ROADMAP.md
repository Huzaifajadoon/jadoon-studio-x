# Jadoon Studio X — Engineering Roadmap

Current baseline: **Media3 `1.6.1`**, **108 commands / 69 editable**, GitHub Actions CI & Debug APK build green.

## Completed (Phases 1–6)
- **Phase 1 — Hardening & Fixes:** 69 editable commands flagged via `CommandRegistry.editableVerbs()`, strict `resolveClip()` (no silent wrong-clip edits), macro UUID stripping + real-UUID test, GitHub Actions `env.HAS_KEYSTORE` fix, `clip.speed` text updated to `0.1–8.0x`.
- **Phase 2 — Preview ↔ Export Parity:** Shared `overlayTransitionEnvelope()` for live preview and export, `flipH`/`flipV` on overlays, custom `.ttf`/`.otf` font loading in `StageView`, updated `fxKey` triggers (`tiltX/Y`, transitions, transform, opacity), track-ordered PiP lane packing in `ExportManager`.
- **Phase 3 — Timeline Performance & UX:** Vertical track scrolling with pinned ruler, viewport culling for clips/markers/ruler ticks, precomputed `snapEdges`, async `MediaProbe.durationMs` on trim handle, `LruCache` filmstrip thumbnails, SHA-256 waveform cache keys, pinned `HH:MM:SS:FF` SMPTE timecode badge.
- **Phase 4 — Engine Memory & Playback:** Structural `HistoryDelta` undo/redo stack (120 steps, no-op suppression), 60 ms scrub / 180 ms play drift thresholds, IO warmup for upcoming video clip URIs.
- **Phase 5 — Pro Captions & Audio:** WebVTT (`toVtt`), word-level SRT (`toWordLevelSrt`), YouTube chapter formatting (`formatYouTubeChapters` + `chapters.export` command), and `audio.normalize` presets (`podcast`, `youtube`, `reels`/`tiktok`/`shorts`, `broadcast`).
- **Phase 6 — Hot-Update Schema & Docs:** Standalone `RemoteManifest` JSON parser (`data/RemoteManifest.kt`) and synced `README.md` / `ROADMAP.md`.

## Remaining Future Upgrades
- True 3D perspective GL quad shader for `tiltX`/`tiltY` in export (currently 2D skew approximation).
- Vertical drag-between-tracks and draggable keyframe diamonds on `TimelineView`.
- Gapless ExoPlayer playlist, live multi-track PiP video decoding, and low-res `proxyUri` scrub caching.
- Offline ITU-R BS.1770 PCM LUFS scanning, dynamic sidechain ducking envelope, Bézier speed-ramp curves, and optical-flow slow-motion interpolation.
- Live HTTPS `manifest.json` fetching/failover wiring, downloadable Google Fonts picker UI, and async poll/download pipelines for specialist AI APIs.
