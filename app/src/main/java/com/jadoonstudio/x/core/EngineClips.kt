package com.jadoonstudio.x.core

/** clip.* and kf.* command implementations. */
internal fun Engine.clipCmd(verb: String, p: Parsed): CmdResult {
    when (verb) {
        "clip.add" -> {
            val kind = runCatching { ClipKind.valueOf(p.str("kind", "text").uppercase()) }.getOrElse { ClipKind.TEXT }
            val track = p.str("track").ifBlank { defaultTrack(kind) }
            val existingTarget = state.project.track(track)
            if (existingTarget != null) {
                if (existingTarget.isAudio != (kind == ClipKind.AUDIO)) {
                    return err("cannot place ${kind.name.lowercase()} clip on ${if (existingTarget.isAudio) "audio" else "visual"} track '${existingTarget.id}'")
                }
                if (existingTarget.locked) return err("track '${existingTarget.id}' is locked")
            }
            val start = p.l("start", state.playheadMs)
            val dur = p.l("dur", if (kind == ClipKind.TEXT || kind == ClipKind.SHAPE) 3000L else 4000L)
            val uri = p.str("uri").ifBlank { null }
            val realDur = if (uri != null && (kind == ClipKind.VIDEO || kind == ClipKind.AUDIO)) host.probeDurationMs(uri).coerceAtLeast(500L) else dur
            val clip = Clip(
                trackId = ensureTrack(track, kind), kind = kind,
                name = p.str("name", kind.name.lowercase()), uri = uri,
                startMs = start, durationMs = realDur,
                text = p.str("text", p.positional),
                textColorHex = p.str("color", "#FFFFFF"),
                fontSizeSp = p.f("size", 26f),
                shapeColorHex = p.str("color", "#9B5CFF"),
                shapeType = p.str("type", "rect").lowercase()
            )
            mutate { it.copy(clips = it.clips + clip) }
            select(clip.id)
            return ok("Added ${kind.name.lowercase()} clip")
        }
        "clip.select" -> {
            val c = resolveClip(p) ?: return err("no match")
            select(c.id); return ok("Selected ${c.name}")
        }
        "clip.delete" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            mutate { it.copy(clips = it.clips.filterNot { x -> x.id == c.id }) }
            if (state.selectedClipId == c.id) select(null)
            return ok("Deleted ${c.name}")
        }
        "clip.duplicate" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val copy = c.copy(id = java.util.UUID.randomUUID().toString(), startMs = c.endMs, name = c.name + " copy")
            mutate { it.copy(clips = it.clips + copy) }
            select(copy.id); return ok("Duplicated")
        }
        "clip.split" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val at = p.l("at", state.playheadMs)
            if (at <= c.startMs + 40 || at >= c.endMs - 40) return err("split point must be inside the clip")
            val local = at - c.startMs
            val (leftKfs, rightKfs) = splitKeyframes(c, local / 1000f)
            val left = c.copy(durationMs = local, kfs = leftKfs)
            val right = c.copy(
                id = java.util.UUID.randomUUID().toString(), startMs = at,
                durationMs = c.endMs - at,
                sourceOffsetMs = c.sourceOffsetMs + (local * c.speed).toLong(),
                kfs = rightKfs
            )
            mutate { it.copy(clips = it.clips.map { x -> if (x.id == c.id) left else x } + right) }
            return ok("Split at $at")
        }
        "clip.trim" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val s = p.l("start", c.sourceOffsetMs)
            val e = p.l("end", c.sourceOffsetMs + (c.durationMs * c.speed).toLong())
            if (e <= s + 40) return err("end must be after start")
            mutateClip(c.id) { it.copy(sourceOffsetMs = s, durationMs = ((e - s) / it.speed).toLong().coerceAtLeast(40L)) }
            return ok("Trimmed source ${s}–${e}ms")
        }
        "clip.move" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val start = p.l("start", c.startMs).coerceAtLeast(0L)
            val requestedTrack = p.str("track").ifBlank { c.trackId }
            val existingDest = state.project.track(requestedTrack)
            if (existingDest != null) {
                if (existingDest.isAudio != (c.kind == ClipKind.AUDIO)) {
                    return err("cannot move ${c.kind.name.lowercase()} clip to ${if (existingDest.isAudio) "audio" else "visual"} track '${existingDest.id}'")
                }
                if (existingDest.locked) return err("track '${existingDest.id}' is locked")
            }
            val resolvedTrack = ensureTrack(requestedTrack, c.kind)
            val delta = start - c.startMs
            val grp = c.groupId
            if (!grp.isNullOrBlank() && delta != 0L && p.b("group", true)) {
                val lockedTracks = state.project.tracks.filter { it.locked }.map { it.id }.toSet()
                if (state.project.clips.any { it.groupId == grp && it.trackId in lockedTracks }) {
                    return err("cannot move group '$grp': one or more clips are on a locked track")
                }
                mutate { pr -> pr.copy(clips = pr.clips.map { item ->
                    when {
                        item.id == c.id -> item.copy(startMs = start, trackId = resolvedTrack)
                        item.groupId == grp -> item.copy(startMs = (item.startMs + delta).coerceAtLeast(0L))
                        else -> item
                    }
                }) }
                return ok("Moved group '$grp' to ${start}ms")
            }
            mutateClip(c.id) { it.copy(startMs = start, trackId = resolvedTrack) }
            return ok("Moved to ${start}ms")
        }
        "clip.resize" -> {
            val c = needClip(p)
            val dur = p.l("dur", c.durationMs).coerceAtLeast(40L)
            mutateClip(c.id) { it.copy(durationMs = dur) }
            return ok("Duration ${dur}ms")
        }
        "clip.speed" -> {
            val c = needClip(p)
            val v = p.f("v", 1f).coerceIn(0.1f, 8f)
            mutateClip(c.id) { it.copy(speed = v) }
            return ok("Speed ${v}x")
        }
        "clip.volume" -> {
            val c = needClip(p)
            mutateClip(c.id) { it.copy(volume = p.f("v", 1f).coerceIn(0f, 2f)) }
            return ok("Volume set")
        }
        "clip.mute" -> {
            val c = needClip(p)
            mutateClip(c.id) { it.copy(muted = p.b("on", !it.muted)) }
            return ok(if (state.project.clip(c.id)?.muted == true) "Muted" else "Unmuted")
        }
        "clip.text" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    text = p.str("text", p.positional.ifBlank { it.text }),
                    fontFamily = p.str("font", it.fontFamily),
                    textColorHex = p.str("color", it.textColorHex),
                    fontSizeSp = p.f("size", it.fontSizeSp).coerceIn(8f, 160f),
                    fontWeight = p.i("weight", it.fontWeight).coerceIn(300, 900),
                    bold = p.b("bold", it.bold),
                    italic = p.b("italic", it.italic),
                    textAlign = p.str("align", it.textAlign).lowercase(),
                    letterSpacing = p.f("spacing", it.letterSpacing).coerceIn(-4f, 24f),
                    lineHeight = p.f("lineheight", it.lineHeight).coerceIn(0.8f, 2.5f),
                    shadowBlur = p.f("shadow", it.shadowBlur).coerceIn(0f, 60f),
                    glowBlur = p.f("glow", it.glowBlur).coerceIn(0f, 60f),
                    glowColorHex = p.str("glowcolor", it.glowColorHex),
                    strokeWidth = p.f("stroke", it.strokeWidth).coerceIn(0f, 12f),
                    strokeColorHex = p.str("strokecolor", it.strokeColorHex),
                    bgColorHex = p.str("bg", it.bgColorHex)
                )
            }
            return ok("Text updated")
        }
        "clip.shape" -> {
            val c = needClip(p)
            val type = p.str("type", c.shapeType).lowercase()
            mutateClip(c.id) {
                it.copy(
                    shapeType = if (type in Catalogs.SHAPES) type else it.shapeType,
                    shapeColorHex = p.str("color", p.positional.ifBlank { it.shapeColorHex }),
                    cornerRadius = p.f("radius", it.cornerRadius).coerceIn(0f, 120f)
                )
            }
            return ok("Shape updated")
        }
        "clip.transform" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    offsetX = p.f("x", it.offsetX).coerceIn(-1f, 1f),
                    offsetY = p.f("y", it.offsetY).coerceIn(-1f, 1f),
                    scale = p.f("scale", it.scale).coerceIn(0.05f, 8f),
                    rotation = p.f("rot", it.rotation),
                    opacity = p.f("opacity", it.opacity).coerceIn(0f, 1f),
                    flipH = p.b("fliph", it.flipH),
                    flipV = p.b("flipv", it.flipV),
                    tiltX = p.f("tiltx", it.tiltX).coerceIn(-60f, 60f),
                    tiltY = p.f("tilty", it.tiltY).coerceIn(-60f, 60f)
                )
            }
            return ok("Transform updated")
        }
        "clip.crop" -> {
            val c = needClip(p)
            mutateClip(c.id) {
                it.copy(
                    cropT = p.f("t", it.cropT).coerceIn(0f, 45f),
                    cropB = p.f("b", it.cropB).coerceIn(0f, 45f),
                    cropL = p.f("l", it.cropL).coerceIn(0f, 45f),
                    cropR = p.f("r", it.cropR).coerceIn(0f, 45f)
                )
            }
            return ok("Crop updated")
        }
        "clip.color" -> {
            val c = needClip(p)
            val lut = p.str("lut", c.lut)
            if (Luts.find(lut) == null) return err("unknown lut '$lut'")
            mutateClip(c.id) {
                it.copy(
                    lut = Luts.find(lut)!!.id,
                    brightness = p.f("brightness", it.brightness).coerceIn(0.2f, 2.5f),
                    contrast = p.f("contrast", it.contrast).coerceIn(0.2f, 2.5f),
                    saturation = p.f("saturation", it.saturation).coerceIn(0f, 3f),
                    temperature = p.f("temp", it.temperature).coerceIn(-100f, 100f),
                    tint = p.f("tint", it.tint).coerceIn(-100f, 100f)
                )
            }
            return ok("Color: $lut")
        }
        "clip.name" -> {
            val c = needClip(p)
            mutateClip(c.id) { it.copy(name = p.str("name", p.positional.ifBlank { it.name })) }
            return ok("Renamed clip")
        }
        "clip.fade" -> {
            val c = needClip(p)
            val dir = p.str("dir", p.positional.ifBlank { "in" }).lowercase()
            val d = (p.l("dur", 600L) / 1000f).coerceIn(0.05f, c.durationMs / 1000f)
            val durSec = c.durationMs / 1000f
            val base = Keyframe(0f, c.offsetX, c.offsetY, c.scale, c.rotation, c.opacity)
            val kfs = c.kfs.toMutableList()
            if (dir == "out") {
                kfs.add(base.copy(timeSec = (durSec - d).coerceAtLeast(0f), opacity = c.opacity))
                kfs.add(base.copy(timeSec = durSec, opacity = 0f))
            } else {
                kfs.add(base.copy(timeSec = 0f, opacity = 0f))
                kfs.add(base.copy(timeSec = d, opacity = c.opacity))
            }
            mutateClip(c.id) { it.copy(kfs = kfs.sortedBy { k -> k.timeSec }) }
            return ok("Fade $dir ${d}s")
        }
        "kf.add" -> {
            val c = needClip(p)
            val at = p.l("at", (state.playheadMs - c.startMs).coerceAtLeast(0L)) / 1000f
            val cur = interpolate(c, at)
            val k = Keyframe(
                timeSec = at,
                x = p.f("x", cur.x), y = p.f("y", cur.y),
                scale = p.f("scale", cur.scale), rotation = p.f("rot", cur.rotation),
                opacity = p.f("opacity", cur.opacity)
            )
            mutateClip(c.id) { it.copy(kfs = (it.kfs.filterNot { x -> kotlin.math.abs(x.timeSec - at) < 0.02f } + k).sortedBy { x -> x.timeSec }) }
            return ok("Keyframe at ${at}s")
        }
        "kf.clear" -> {
            val c = needClip(p)
            mutateClip(c.id) { it.copy(kfs = emptyList()) }
            return ok("Keyframes cleared")
        }
                "kf.list" -> {
            val c = needClip(p)
            if (c.kfs.isEmpty()) return ok("No keyframes on '${c.name}'")
            return ok(c.kfs.joinToString("; ") { "${it.timeSec}s x=${it.x} y=${it.y} s=${it.scale} r=${it.rotation} o=${it.opacity}" })
        }
        "kf.remove" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val at = p.l("at", (state.playheadMs - c.startMs).coerceAtLeast(0L)) / 1000f
            val next = c.kfs.filterNot { kotlin.math.abs(it.timeSec - at) < 0.05f }
            if (next.size == c.kfs.size) return err("no keyframe near ${at}s")
            mutate { pr -> pr.copy(clips = pr.clips.map { if (it === c) it.copy(kfs = next) else it }) }
            return ok("Removed keyframe near ${at}s")
        }
        "kf.update" -> {
            val c = needClip(p)
            if (isLocked(c)) return err("track '${c.trackId}' is locked")
            val at = p.l("at", (state.playheadMs - c.startMs).coerceAtLeast(0L)) / 1000f
            val old = c.kfs.minByOrNull { kotlin.math.abs(it.timeSec - at) }
                ?.takeIf { kotlin.math.abs(it.timeSec - at) < 0.2f }
                ?: return err("no keyframe near ${at}s")
            val updated = old.copy(
                x = p.f("x", old.x), y = p.f("y", old.y),
                scale = p.f("scale", old.scale), rotation = p.f("rot", old.rotation),
                opacity = p.f("opacity", old.opacity)
            )
            mutate { pr -> pr.copy(clips = pr.clips.map { if (it === c) it.copy(kfs = (it.kfs.filterNot { k -> k === old } + updated).sortedBy { k -> k.timeSec }) else it }) }
            return ok("Updated keyframe at ${updated.timeSec}s")
        }
        "kf.easing" -> {
            val c = needClip(p)
            val rawCurve = p.str("curve", "").trim()
            if (rawCurve.isNotEmpty()) {
                val nums = rawCurve.split(",").mapNotNull { it.trim().toFloatOrNull() }
                if (nums.size != 4) return err("curve requires 4 numbers: x1,y1,x2,y2")
                val clamped = listOf(
                    nums[0].coerceIn(0f, 1f),
                    nums[1].coerceIn(-0.4f, 1.6f),
                    nums[2].coerceIn(0f, 1f),
                    nums[3].coerceIn(-0.4f, 1.6f)
                )
                mutateClip(c.id) { it.copy(kfCurve = clamped) }
                return ok("Easing curve ${clamped.joinToString(",") { "%.2f".format(it) }}")
            }
            val preset = p.str("preset", p.positional.ifBlank { "smooth" }).lowercase()
            if (EASING_PRESETS.none { it.id == preset }) return err("unknown preset '$preset'")
            mutateClip(c.id) { it.copy(kfCurve = easingCurve(preset)) }
            return ok("Easing $preset")
        }
        else -> {
            val near = CommandRegistry.specs.filter { it.id.startsWith(verb.substringBefore('.')) }.take(4).joinToString(", ") { it.id }
            return err("unknown command '$verb'${if (near.isNotBlank()) " — did you mean: $near?" else ""}")
        }
    }
}
/** Splits a clip's keyframes at [localSec], inserting interpolated boundary keyframes on both halves. */
internal fun splitKeyframes(c: Clip, localSec: Float): Pair<List<Keyframe>, List<Keyframe>> {
    if (c.kfs.isEmpty()) return emptyList<Keyframe>() to emptyList()
    val atPt = interpolate(c, localSec)
    val boundary = Keyframe(
        timeSec = localSec, x = atPt.x, y = atPt.y,
        scale = atPt.scale, rotation = atPt.rotation, opacity = atPt.opacity
    )
    val left = (c.kfs.filter { it.timeSec < localSec - 0.001f } + boundary).sortedBy { it.timeSec }
    val right = (listOf(boundary.copy(timeSec = 0f)) +
        c.kfs.filter { it.timeSec > localSec + 0.001f }.map { it.copy(timeSec = it.timeSec - localSec) })
        .sortedBy { it.timeSec }
    return left to right
}
