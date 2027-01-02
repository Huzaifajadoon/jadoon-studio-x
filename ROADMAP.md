# Jadoon Studio X — Engineering Roadmap

Active architecture and parity items remaining after Phase 1 hardening (Media3 `1.6.1`, 107 commands / 69 editable):

1. **Preview ↔ Export Parity (Phase 2)** — Custom `.ttf`/`.otf` fonts in live `StageView`, missing `fxKey` triggers (`tiltX/Y`, transitions, transform, opacity), `flipH`/`flipV` and transition envelopes on live overlays, track-ordered PiP lane packing in `ExportManager`, and true 3D perspective tilt.
2. **Timeline Performance & UX (Phase 3)** — Viewport-culled timeline + vertical scroll, precomputed `snapTargets` (remove O(N²)), async `MediaProbe`, uncapped SHA-256 cached PCM waveforms, cached/recycled video filmstrips, vertical drag between tracks, draggable keyframe diamonds, and SMPTE `HH:MM:SS:FF` timecode.
3. **Engine Memory & Playback (Phase 4)** — Delta-patch undo/redo stack, gapless preview prefetch/playlist, live multi-track PiP preview, and low-res scrub proxy caching (`proxyUri`).
4. **Pro Video, Audio & Captions (Phase 5)** — Bézier speed-ramp curves, true K-weighted ITU-R BS.1770 LUFS normalization + dynamic sidechain ducking envelope, file-based auto-captions with word-level timestamps, dedicated `chapters` field with YouTube chapter export, and optional optical-flow slow-motion interpolation.
5. **Real Fonts, Specialists & Hot-Update Platform (Phase 6)** — On-demand downloadable Google Fonts catalog (replacing ~6 system family fallbacks), async poll/download/import pipelines for Runway/Kling/Deepgram/AssemblyAI/Shotstack/TwelveLabs, upgraded local AI agent brains (dead-air cuts, shot matching, varied SFX), and remote `manifest.json` hot-updates with provider failover.
