package com.jadoonstudio.x.core

import java.util.UUID

/**
 * Pro editing commands completing full hzf-tv parity + PC-grade audio, VFX,
 * SFX, masks, blends, chroma key, markers, beat sync, grouping, and batch tools.
 * Kept modular so adding or upgrading a feature never disturbs core files.
 */
internal fun Engine.extraProCmd(verb: String, p: Parsed): CmdResult? {
    val proj = state.project
    when (verb) {
        // Project extensions
        "project.bg" -> {
            val hex = p.str("hex", p.positional.ifBlank { "#090412" })
            mutate { it.copy(bgHex = hex) }
            return ok("Background $hex")
        }
        "project.fps" -> {
            val v = p.i("v", p.positional.toIntOrNull() ?: 30).coerceIn(24, 60)
            mutate { it.copy(fps = v) }
            return ok("FPS $v")
        }
        "project.backup" -> {
            val id = p.str("id")
            val includeMedia = p.b("media", false)
            return ok(host.backupProject(id, includeMedia))
        }
        "project.restore" -> {
            val path = p.str("path", p.positional)
            return ok(host.restoreProject(path))
        }
        "import.url" -> {
            val url = p.str("url", p.positional).trim()
            if (url.isBlank() || !(url.startsWith("http://") || url.startsWith("https://"))) {
                return err("url= must be a direct http:// or https:// media link")
            }
            val start = p.l("start", 0L).coerceAtLeast(0L)
            val end = p.l("end", 0L).coerceAtLeast(0L)
            val quality = p.str("quality", "auto")
            return ok(host.importUrl(url, start, end, quality))
        }
        "track.reorder" -> {
            val id = p.str("id")
            val dir = p.str("dir", p.positional.ifBlank { "up" }).lowercase()
            val idx = proj.tracks.indexOfFirst { it.id == id }
            if (idx < 0) return err("track '$id' not found")
            val targetIdx = if (dir == "down") idx + 1 else idx - 1
            if (targetIdx !in proj.tracks.indices) return ok("Track already at edge")
            val list = proj.tracks.toMutableList()
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            mutate { it.copy(tracks = list) }
            return ok("Moved track ${item.name} $dir")
        }
        "project.duplicate" -> {
            val copy = proj.copy(
                id = UUID.randomUUID().toString(),
                name = proj.name + " Copy",
                createdAt = System.currentTimeMillis()
            )
            adoptProject(copy, resetHistory = false)
            return ok("Duplicated project '${copy.name}'")
        }

        // Batch & pro clip tools
        "clip.split_all" -> {
            val at = p.l("at", state.playheadMs)
            val locked = proj.tracks.filter { it.locked }.map { it.id }.toSet()
            var count = 0
            val next = mutableListOf<Clip>()
            for (c in proj.clips) {
                if (c.trackId !in locked && at > c.startMs + 40 && at < c.endMs - 40) {
                    val local = at - c.startMs
                    val (leftKfs, rightKfs) = splitKeyframes(c, local / 1000f)
                    next.add(c.copy(durationMs = local, kfs = leftKfs))
                    next.add(c.copy(
                        id = UUID.randomUUID().toString(),
                        startMs = at,
                        durationMs = c.endMs - at,
                        sourceOffsetMs = c.sourceOffsetMs + (local * c.speed).toLong(),
                        kfs = rightKfs
                    ))
                    count++
                } else {
                    next.add(c)
                }
            }
            if (count == 0) return err("no unlocked clips span ${at}ms")
            mutate { it.copy(clips = next) }
            return ok("Split $count clip(s) at ${at}ms")
        }
        "clip.trim_left" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val at = p.l("at", state.playheadMs)
            if (at <= c.startMs + 40 || at >= c.endMs - 40) return err("playhead must be inside clip")
            val cut = at - c.startMs
            val (_, rightKfs) = splitKeyframes(c, cut / 1000f)
            mutateClip(c.id) {
                it.copy(
                    startMs = at,
                    durationMs = it.endMs - at,
                    sourceOffsetMs = it.sourceOffsetMs + (cut * it.speed).toLong(),
                    kfs = rightKfs
                )
            }
            return ok("Trimmed left at ${at}ms")
        }
        "clip.trim_right" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val at = p.l("at", state.playheadMs)
            if (at <= c.startMs + 40 || at >= c.endMs - 40) return err("playhead must be inside clip")
                        val (leftKfs, _) = splitKeyframes(c, (at - c.startMs) / 1000f)
            mutateClip(c.id) { it.copy(durationMs = at - it.startMs, kfs = leftKfs) }
            return ok("Trimmed right at ${at}ms")
        }
        "clip.reset" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    speed = 1f, volume = 1f, muted = false,
                    pan = 0f, fadeInMs = 0L, fadeOutMs = 0L,
                    eqLow = 0f, eqMid = 0f, eqHigh = 0f,
                    audioPreset = "flat", isolateMode = "flat",
                    shadowBlur = 0f, glowBlur = 0f, strokeWidth = 0f,
                    scale = 1f, offsetX = 0f, offsetY = 0f, rotation = 0f, opacity = 1f,
                    flipH = false, flipV = false, tiltX = 0f, tiltY = 0f,
                    cropT = 0f, cropB = 0f, cropL = 0f, cropR = 0f,
                    lut = "none", brightness = 1f, contrast = 1f, saturation = 1f,
                    hue = 0f, blur = 0f, vignette = 0f, sharpen = 0f, grain = 0f,
                    temperature = 0f, tint = 0f, fxPreset = "none",
                    mask = "none", maskFeather = 0f, cornerRadius = 0f,
                    blendMode = "source-over", anim = "none",
                    chromaEnabled = false, transitionIn = "none", transitionOut = "none",
                    kfCurve = listOf(0.42f, 0f, 0.58f, 1f), kfs = emptyList()
                )
            }
            return ok("Reset ${c.name}")
        }
        "clip.extract_audio" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            if (c.kind != ClipKind.VIDEO) return err("select a video clip to extract audio")
            val existingS1 = state.project.track("S1")
            if (existingS1 != null && existingS1.locked) return err("track 'S1' is locked")
            val audioTrack = ensureTrack("S1", ClipKind.AUDIO)
            val extracted = c.copy(
                id = UUID.randomUUID().toString(),
                trackId = audioTrack,
                kind = ClipKind.AUDIO,
                name = "${c.name} (Audio)",
                muted = false,
                volume = c.volume
            )
            mutate { pr ->
                pr.copy(clips = pr.clips.map { if (it.id == c.id) it.copy(muted = true) else it } + extracted)
            }
            return ok("Extracted audio to $audioTrack")
        }
                "clip.group" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val all = p.b("all", false)
            val tag = p.str("tag", p.positional.ifBlank { "grp-${c.trackId}" })
            mutate { pr ->
                pr.copy(clips = pr.clips.map { clip ->
            val hit = if (all) clip.trackId == c.trackId else clip.id == c.id
                    if (hit) clip.copy(groupId = tag) else clip
                })
            }
            return ok(if (all) "Grouped track ${c.trackId} as '$tag'" else "Grouped '${c.name}' as '$tag'")
        }
        "clip.ungroup" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val g = c.groupId ?: return ok("Clip is not grouped")
            val lockedIds = state.project.tracks.filter { it.locked }.map { it.id }.toSet()
            if (state.project.clips.any { it.groupId == g && it.trackId in lockedIds }) return err("cannot ungroup '$g': track locked")
            mutate { pr ->
                pr.copy(clips = pr.clips.map { if (it.groupId == g) it.copy(groupId = null) else it })
            }
            return ok("Ungrouped '$g'")
        }
        "clip.layer_up" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val isAudio = c.kind == ClipKind.AUDIO
            val idx = proj.tracks.indexOfFirst { it.id == c.trackId }
            if (idx <= 0) return err("already on top track")
            val target = proj.tracks[idx - 1]
            if (target.isAudio != isAudio) {
                return err("cannot move ${c.kind.name.lowercase()} clip to ${if (target.isAudio) "audio" else "visual"} track '${target.id}'")
            }
            mutateClip(c.id) { it.copy(trackId = target.id) }
            return ok("Moved to ${target.id}")
        }
        "clip.layer_down" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val isAudio = c.kind == ClipKind.AUDIO
            val idx = proj.tracks.indexOfFirst { it.id == c.trackId }
            if (idx < 0 || idx >= proj.tracks.lastIndex) return err("already on bottom track")
            val target = proj.tracks[idx + 1]
            if (target.isAudio != isAudio) {
                return err("cannot move ${c.kind.name.lowercase()} clip to ${if (target.isAudio) "audio" else "visual"} track '${target.id}'")
            }
            mutateClip(c.id) { it.copy(trackId = target.id) }
            return ok("Moved to ${target.id}")
        }

        // Blend, Mask, VFX, FX, Chroma Key, Transition, Anim
        "clip.blend" -> {
            val c = needClip(p)
            val mode = p.str("mode", p.positional.ifBlank { "source-over" }).lowercase()
            if (mode !in Catalogs.BLENDS) return err("unknown blend '$mode'")
            mutateClip(c.id) { it.copy(blendMode = mode) }
            return ok("Blend $mode")
        }
        "clip.mask" -> {
            val c = needClip(p)
            val shape = p.str("shape", p.positional.ifBlank { c.mask }).lowercase()
            if (shape !in Catalogs.MASKS) return err("unknown mask '$shape'")
            mutateClip(c.id) {
                it.copy(
                    mask = shape,
                    maskFeather = p.f("feather", it.maskFeather).coerceIn(0f, 40f),
                    cornerRadius = p.f("radius", it.cornerRadius).coerceIn(0f, 120f)
                )
            }
            return ok("Mask $shape")
        }
        "clip.vfx" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    hue = p.f("hue", it.hue).coerceIn(-180f, 180f),
                    blur = p.f("blur", it.blur).coerceIn(0f, 20f),
                    vignette = p.f("vignette", it.vignette).coerceIn(0f, 100f),
                    sharpen = p.f("sharpen", it.sharpen).coerceIn(0f, 100f),
                    grain = p.f("grain", it.grain).coerceIn(0f, 100f)
                )
            }
            return ok("VFX updated")
        }
        "clip.fx" -> {
            val c = needClip(p)
            val q = p.str("preset", p.positional)
            if (q.equals("none", ignoreCase = true) || q.isBlank()) {
                mutateClip(c.id) { it.copy(fxPreset = "none") }
                return ok("FX cleared")
            }
            val fx = Catalogs.findFx(q) ?: return err("unknown fx '$q'")
            mutateClip(c.id) { it.copy(fxPreset = fx.id) }
            return ok("FX ${fx.label}")
        }
        "clip.chroma" -> {
            val c = needClip(p)
            val on = p.b("on", !c.chromaEnabled)
            mutateClip(c.id) {
                it.copy(
                    chromaEnabled = on,
                    chromaHex = p.str("hex", it.chromaHex),
                    chromaTolerance = p.f("tol", it.chromaTolerance).coerceIn(1f, 100f),
                    chromaFeather = p.f("feather", it.chromaFeather).coerceIn(0f, 50f),
                    chromaSpill = p.f("spill", it.chromaSpill).coerceIn(0f, 100f)
                )
            }
            return ok(if (on) "Chroma key ON" else "Chroma key OFF")
        }
        "clip.transition" -> {
            val c = needClip(p)
            val trIn = if (p.has("in")) Catalogs.findTransition(p.str("in"))?.id ?: "none" else c.transitionIn
            val trOut = if (p.has("out")) Catalogs.findTransition(p.str("out"))?.id ?: "none" else c.transitionOut
            val dur = p.l("dur", c.transitionDurMs).coerceIn(100L, 3000L)
            mutateClip(c.id) { it.copy(transitionIn = trIn, transitionOut = trOut, transitionDurMs = dur) }
            return ok("Transition in=$trIn out=$trOut")
        }
        "clip.anim" -> {
            val c = needClip(p)
            val anim = p.str("anim", p.positional.ifBlank { "none" }).lowercase()
            if (anim !in Catalogs.ANIMS) return err("unknown anim '$anim'")
            mutateClip(c.id) { it.copy(anim = anim) }
            return ok("Anim $anim")
        }

        // Pro Audio & SFX
        "audio.preset" -> {
            val c = needClip(p)
            val ap = Catalogs.findAudioPreset(p.str("preset", p.positional)) ?: return err("unknown audio preset")
            mutateClip(c.id) {
                it.copy(
                    audioPreset = ap.id,
                    eqLow = ap.lowDb, eqMid = ap.midDb, eqHigh = ap.highDb,
                    volume = ap.gain.coerceIn(0f, 2f)
                )
            }
            return ok("Audio preset: ${ap.label}")
        }
        "audio.eq" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    eqLow = p.f("low", it.eqLow).coerceIn(-12f, 12f),
                    eqMid = p.f("mid", it.eqMid).coerceIn(-12f, 12f),
                    eqHigh = p.f("high", it.eqHigh).coerceIn(-12f, 12f)
                )
            }
            return ok("EQ updated")
        }
        "audio.pan" -> {
            val c = needClip(p)
            val v = p.f("v", p.positional.toFloatOrNull() ?: 0f).coerceIn(-100f, 100f)
            mutateClip(c.id) { it.copy(pan = v) }
            return ok("Pan ${v.toInt()}")
        }
        "audio.fade" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    fadeInMs = p.l("in", it.fadeInMs).coerceIn(0L, it.durationMs),
                    fadeOutMs = p.l("out", it.fadeOutMs).coerceIn(0L, it.durationMs)
                )
            }
            return ok("Audio fade updated")
        }
        "audio.isolate" -> {
            val c = needClip(p)
            val mode = p.str("mode", p.positional.ifBlank { "flat" }).lowercase()
            val (low, mid, high) = when (mode) {
                "voice" -> Triple(-4f, 4f, 2f)
                "music" -> Triple(3f, -4f, 3f)
                else -> Triple(0f, 0f, 0f)
            }
            mutateClip(c.id) { it.copy(isolateMode = mode, eqLow = low, eqMid = mid, eqHigh = high) }
            val label = when (mode) {
                "voice" -> "Voice Boost EQ"
                "music" -> "Music Scoop EQ"
                else -> "Flat EQ"
            }
            return ok("EQ mode: $label (3-band EQ, not AI stem separation)")
        }
        "audio.duck" -> {
            val level = p.f("level", 0.35f).coerceIn(0.05f, 1f)
            val rampMs = p.l("ramp", 250L).coerceIn(50L, 1500L)
            var count = 0
            val voiceWindows = state.project.clips.filter { c ->
                !c.muted && (c.kind == ClipKind.AUDIO || c.kind == ClipKind.VIDEO) && (
                    c.isolateMode.equals("voice", ignoreCase = true) ||
                    state.project.track(c.trackId)?.name?.lowercase().orEmpty().let { tn ->
                        listOf("voice", "vo", "dialog", "speech", "mic", "narrat").any { tn.contains(it) }
                    }
                )
            }
            val lockedIds = state.project.tracks.filter { it.locked }.map { it.id }.toSet()
            mutate { pr ->
                pr.copy(clips = pr.clips.map { c ->
                    val isSpeech = voiceWindows.any { it.id == c.id }
                    val overlapsVoice = voiceWindows.isEmpty() || voiceWindows.any { v -> c.startMs < v.endMs && c.endMs > v.startMs }
                    if (c.kind == ClipKind.AUDIO && c.trackId !in lockedIds && c.sfxPreset.isBlank() && !isSpeech && overlapsVoice) {
                        count++
                        c.copy(
                            volume = level,
                            fadeInMs = maxOf(c.fadeInMs, rampMs.coerceAtMost(c.durationMs / 2)),
                            fadeOutMs = maxOf(c.fadeOutMs, rampMs.coerceAtMost(c.durationMs / 2))
                        )
                    } else c
                })
            }
            val scopeNote = if (voiceWindows.isEmpty()) "no voice track labeled — applied to all non-SFX beds" else "overlapping ${voiceWindows.size} voice clip(s)"
            return ok("Ducked $count music/bed clip(s) ($scopeNote) to ${(level * 100).toInt()}% with ${rampMs}ms ramp")
        }
        "audio.normalize" -> {
            val mode = p.str("mode").lowercase().trim()
            val presetTarget = when (mode) {
                "podcast" -> -16f
                "youtube" -> -14f
                "reels", "tiktok", "shorts" -> -13f
                "broadcast" -> -23f
                else -> p.f("target", -14f)
            }
            val target = presetTarget.coerceIn(-30f, -1f)
            val label = if (mode.isNotBlank()) "$mode (${target.toInt()} LUFS)" else "${target.toInt()} LUFS"
            // Reference dB-to-linear gain relative to -14 dBFS/LUFS with peak-safe clamp (no offline PCM LUFS scan yet).
            val gain = Math.pow(10.0, ((target - (-14f)) / 20f).toDouble()).toFloat().coerceIn(0.2f, 2f)
            val c = resolveClip(p)
            if (c != null) {
                mutateClip(c.id) { it.copy(volume = gain) }
                return ok("Gain set on ${c.name} for $label target (${"%.2f".format(gain)}x ref; offline PCM scan pending)")
            }
            val lockedIds = state.project.tracks.filter { it.locked }.map { it.id }.toSet()
            mutate { pr -> pr.copy(clips = pr.clips.map { if ((it.kind == ClipKind.AUDIO || it.kind == ClipKind.VIDEO) && it.trackId !in lockedIds) it.copy(volume = gain) else it }) }
            return ok("Gain set on audio/video clips for $label target (${"%.2f".format(gain)}x ref; offline PCM scan pending)")
        }
        "sfx.add" -> {
            val q = p.str("preset", p.positional.ifBlank { "whoosh-tight" })
            val sfx = Catalogs.findSfx(q) ?: return err("unknown sfx '$q'")
            val existingS1 = state.project.track("S1")
            if (existingS1 != null && existingS1.locked) return err("track 'S1' is locked")
            val track = ensureTrack("S1", ClipKind.AUDIO)
            val start = p.l("start", state.playheadMs)
            val clip = Clip(
                trackId = track,
                kind = ClipKind.AUDIO,
                name = "SFX: ${sfx.label}",
                startMs = start,
                durationMs = (sfx.durationSec * 1000f).toLong().coerceAtLeast(150L),
                sfxPreset = sfx.id,
                volume = 0.85f
            )
            mutate { it.copy(clips = it.clips + clip) }
            select(clip.id)
            return ok("Added SFX ${sfx.label}")
        }

        // Timeline Snap, Markers & Beat-Sync
        "timeline.snap" -> {
            val on = p.b("on", !proj.snapEnabled)
            mutate { it.copy(snapEnabled = on) }
            return ok(if (on) "Snap ON" else "Snap OFF")
        }
        "timeline.beats" -> {
            val bpm = p.f("bpm", 120f).coerceIn(40f, 240f)
            val count = p.i("count", 16).coerceIn(1, 128)
            val stepMs = (60000f / bpm).toLong()
            val start = state.playheadMs
            val beats = (0 until count).map { idx ->
                TimelineMarker(timeMs = start + idx * stepMs, label = "Beat ${idx + 1}", colorHex = "#FBBF24")
            }
            mutate { it.copy(markers = (it.markers + beats).sortedBy { m -> m.timeMs }) }
            return ok("Added $count beat markers (${bpm.toInt()} BPM)")
        }
        "chapters.export" -> {
            val sorted = proj.markers.filter { it.timeMs >= 0L }.sortedBy { it.timeMs }.toMutableList()
            if (sorted.isEmpty() || sorted.first().timeMs > 0L) {
                sorted.add(0, TimelineMarker(timeMs = 0L, label = "Intro"))
            }
            val out = sorted.joinToString("\n") { m ->
                val sec = m.timeMs / 1000L
                val h = sec / 3600L
                val min = (sec % 3600L) / 60L
                val s = sec % 60L
                val stamp = if (h > 0L) String.format(java.util.Locale.US, "%d:%02d:%02d", h, min, s)
                            else String.format(java.util.Locale.US, "%02d:%02d", min, s)
                "$stamp ${m.label.trim().ifBlank { "Chapter" }}"
            }
            return ok(out)
        }
        "marker.add" -> {
            val at = p.l("ms", state.playheadMs).coerceAtLeast(0L)
            val label = p.str("label", p.positional.ifBlank { "Marker" })
            mutate { it.copy(markers = (it.markers + TimelineMarker(timeMs = at, label = label)).sortedBy { m -> m.timeMs }) }
            return ok("Marker '$label' at ${at}ms")
        }
        "marker.next" -> {
            val target = proj.markers.map { it.timeMs }.filter { it > state.playheadMs }.minOrNull()
                ?: return err("no marker ahead")
            setState(state.copy(playheadMs = target)); emit(); host.requestSeek(target)
            return ok("Marker ${target}ms")
        }
        "marker.prev" -> {
            val target = proj.markers.map { it.timeMs }.filter { it < state.playheadMs }.maxOrNull()
                ?: return err("no marker before")
            setState(state.copy(playheadMs = target)); emit(); host.requestSeek(target)
            return ok("Marker ${target}ms")
        }
        "marker.clear" -> {
            mutate { it.copy(markers = emptyList()) }
            return ok("Markers cleared")
        }
                "marker.delete" -> {
            val label = p.str("label", p.positional).trim()
            val hasMs = p.has("ms")
            val at = if (hasMs) p.l("ms", state.playheadMs) else state.playheadMs
            val before = proj.markers.size
            val next = proj.markers.filterNot { m ->
                if (label.isNotBlank()) m.label.equals(label, ignoreCase = true)
                else kotlin.math.abs(m.timeMs - at) <= 250L
            }
            if (next.size == before) return err("no matching marker found")
            mutate { it.copy(markers = next) }
            return ok("Deleted ${before - next.size} marker(s)")
        }
    }
    return null
}

