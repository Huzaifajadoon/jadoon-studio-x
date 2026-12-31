# Jadoon Studio X — Engineering Roadmap

Follow-up architecture and parity items tracked after the P0–P2 hardening pass:

1. **Timeline Waveforms & Filmstrips** — Render cached PCM amplitude peaks on audio clips and thumbnail filmstrips on video clips.
2. **SMPTE Timecode (`HH:MM:SS:FF`)** — Replace decimal `MM:SS.cc` clock display with frame-accurate SMPTE timecode keyed to `project.fps`.
3. **NLE Keyboard Shortcuts (`J`/`K`/`L`, `I`/`O`, `B`/`S`)** — Shuttle playback speed control, In/Out range marks, and blade/split shortcuts.
4. **Inline Keyframe Diamonds & Speed-Ramp Curves** — Show draggable keyframe markers directly inside timeline clips plus visual Bézier speed curves.
5. **Real Multi-Track Video Compositing** — Composite secondary overlapping video tracks visually (PiP/alpha/blend) instead of audio-only fallback lanes in `ExportManager`.
6. **Exported Media3 Speed Remapping** — Apply per-clip speed changes in hardware MP4 export (currently preview-only in Media3 1.5.1).
7. **File-Based PCM RMS / LUFS Normalization & Dynamic Sidechain Ducking** — Replace reference dB target scaling and fixed ducking with a real PCM loudness scan pass and dialogue-triggered envelope follower.
8. **File-Based ASR Word Timestamps** — Connect on-device/cloud ASR adapters to produce word-level animated caption timings.
9. **Proxy Caching** — Generate low-resolution scrub proxies for 4K/high-bitrate footage to keep timeline scrubbing smooth on mid-range devices.
10. **Optical Flow Frame Interpolation** — Optional slow-motion interpolation for sub-1.0x clips.
