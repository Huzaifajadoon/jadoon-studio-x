package com.jadoonstudio.x.core

/** project.*, import, track.*, timeline.*, playhead.* implementations. */
internal fun Engine.miscCmd(verb: String, p: Parsed): CmdResult {
    val proj = state.project
    when (verb) {
        "project.new" -> {
            val ratio = parseRatio(p.str("ratio", "16:9"))
            adoptProject(Project(name = p.str("name", p.positional.ifBlank { "Untitled" }), ratioW = ratio.first, ratioH = ratio.second))
            return ok("New project '${state.project.name}' ${ratio.first}:${ratio.second}")
        }
        "project.rename" -> {
            mutate { it.copy(name = p.str("name", p.positional.ifBlank { it.name })) }
            return ok("Renamed")
        }
        "project.ratio" -> {
            val r = parseRatio(p.str("ratio", p.positional.ifBlank { "16:9" }))
            mutate { it.copy(ratioW = r.first, ratioH = r.second) }
            return ok("Ratio ${r.first}:${r.second}")
        }
        "project.save" -> return ok(host.saveProject())
        "project.load" -> return if (host.loadProject(p.str("id", p.positional))) ok("Project opened") else err("Project not found")
        "project.delete" -> return if (host.deleteProject(p.str("id", p.positional))) ok("Project deleted") else err("Project not found")
        "project.list" -> return ok(host.listProjects())
        "project.meta" -> {
            val k = p.str("key"); val v = p.str("value", p.positional)
            if (k.isBlank()) return err("key= required")
            mutate { it.copy(meta = it.meta + (k to v)) }
            return ok("meta.$k set")
        }

        "import.media" -> {
            val uri = p.str("uri", p.positional)
            if (uri.isBlank()) return err("uri= required")
            val kind = p.str("kind").uppercase().let { runCatching { ClipKind.valueOf(it) }.getOrNull() } ?: host.probeKind(uri)
            val dur = host.probeDurationMs(uri).coerceAtLeast(500L)
            val track = p.str("track").ifBlank { defaultTrack(kind) }
            val existingTarget = state.project.track(track)
            if (existingTarget != null) {
                if (existingTarget.isAudio != (kind == ClipKind.AUDIO)) {
                    return err("cannot import ${kind.name.lowercase()} clip onto ${if (existingTarget.isAudio) "audio" else "visual"} track '${existingTarget.id}'")
                }
                if (existingTarget.locked) return err("track '${existingTarget.id}' is locked")
            }
            val start = p.l("start", state.playheadMs)
            val clip = Clip(
                trackId = ensureTrack(track, kind), kind = kind,
                name = p.str("name", uri.substringAfterLast('/').substringBeforeLast('.').ifBlank { kind.name.lowercase() }),
                uri = uri, startMs = start,
                durationMs = if (kind == ClipKind.IMAGE) p.l("dur", 4000L) else dur
            )
            mutate { it.copy(clips = it.clips + clip) }
            select(clip.id)
            return ok("Imported ${clip.name} (${dur}ms)")
        }

        "track.add" -> {
            val audio = p.b("audio", false)
            val id = (if (audio) "S" else "L") + (proj.tracks.size + 1)
            val name = p.str("name", p.positional.ifBlank { if (audio) "Sound ${proj.tracks.count { it.isAudio } + 1}" else "Overlay ${proj.tracks.count { !it.isAudio } }" })
            mutate { it.copy(tracks = it.tracks + Track(id = uniqueTrackId(id), name = name, isAudio = audio)) }
            return ok("Track added")
        }
        "track.rename" -> {
            val t = proj.tracks.firstOrNull { it.id == p.str("id") } ?: return err("track not found")
            mutate { it.copy(tracks = it.tracks.map { x -> if (x.id == t.id) x.copy(name = p.str("name", p.positional.ifBlank { x.name })) else x }) }
            return ok("Track renamed")
        }
        "track.toggle" -> {
            val t = proj.tracks.firstOrNull { it.id == p.str("id", p.positional) } ?: return err("track not found")
            mutate { it.copy(tracks = it.tracks.map { x -> if (x.id == t.id) x.copy(visible = !x.visible) else x }) }
            return ok("Track visibility toggled")
        }
        "track.lock" -> {
            val t = proj.tracks.firstOrNull { it.id == p.str("id") } ?: return err("track not found")
            mutate { it.copy(tracks = it.tracks.map { x -> if (x.id == t.id) x.copy(locked = p.b("on", !x.locked)) else x }) }
            return ok("Track lock set")
        }
        "track.delete" -> {
            val t = proj.tracks.firstOrNull { it.id == p.str("id", p.positional) } ?: return err("track not found")
            if (t.locked) return err("track '${t.id}' is locked")
            if (proj.tracks.size <= 1) return err("cannot delete the last track")
            mutate { it.copy(tracks = it.tracks.filterNot { x -> x.id == t.id }, clips = it.clips.filterNot { c -> c.trackId == t.id }) }
            return ok("Track deleted")
        }

        "timeline.ripple" -> {
            val lockedIds = proj.tracks.filter { it.locked }.map { it.id }.toSet()
            val tf = p.str("track").trim()
            val vts = proj.clips.filter { it.kind == ClipKind.VIDEO && (tf.isBlank() || it.trackId.equals(tf, true)) }.groupBy { it.trackId }
            if (vts.isEmpty()) return err("no video clips")
            val moves = mutableMapOf<String, Long>(); val gd = mutableMapOf<String, Long>(); var n = 0
            for ((tid, list) in vts) {
                if (tid in lockedIds) continue
                var cur = 0L
                for (v in list.sortedBy { it.startMs }) {
                    val d = cur - v.startMs; moves[v.id] = cur
                    if (!v.groupId.isNullOrBlank() && d != 0L && v.groupId !in gd) gd[v.groupId] = d
                    cur += v.durationMs; n++
                }
            }
            if (n == 0) return err("target video track(s) are locked")
            mutate { it.copy(clips = it.clips.map { c ->
                val direct = moves[c.id]
                when {
                    direct != null -> c.copy(startMs = direct)
                    !c.groupId.isNullOrBlank() && c.trackId !in lockedIds && c.groupId in gd -> c.copy(startMs = (c.startMs + gd.getValue(c.groupId)).coerceAtLeast(0L))
                    else -> c
                }
            }) }
            return ok("Closed gaps ($n clip(s))")
        }

        "playhead.seek" -> {
            val ms = p.l("ms", parseMs(p.positional) ?: 0L).coerceIn(0L, maxOf(proj.durationMs, 0L))
            setState(state.copy(playheadMs = ms)); emit(); host.requestSeek(ms)
            return ok("Seek ${ms}ms")
        }
        "playhead.nudge" -> {
            val ms = (state.playheadMs + p.l("ms", 100L)).coerceIn(0L, maxOf(proj.durationMs, 0L))
            setState(state.copy(playheadMs = ms)); emit(); host.requestSeek(ms)
            return ok("Playhead ${ms}ms")
        }

        else -> return agentMiscCmd(verb, p)
    }
}
