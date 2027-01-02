package com.jadoonstudio.x.core

/**
 * Additive verbs in the 108-command registry (69 editable mutating commands). Kept in its own file so
 * the original engine implementation files stay untouched; [Engine.dispatch]
 * consults this before clip/kf routing. Returns null for verbs it doesn't own.
 */
internal fun Engine.extraCmd(verb: String, p: Parsed): CmdResult? {
    when (verb) {
        "captions.shift" -> {
            val delta = p.l("ms", 0L)
            if (delta == 0L) return err("ms= required (non-zero delta, e.g. captions.shift ms=250)")
            val lockedIds = state.project.tracks.filter { it.locked }.map { it.id }.toSet()
            val allCaps = state.project.clips.filter { it.isCaption }
            if (allCaps.isEmpty()) return err("no caption clips")
            val unlockedCaps = allCaps.filter { it.trackId !in lockedIds }
            if (unlockedCaps.isEmpty()) return err("all caption tracks are locked")
            mutate { pr ->
                pr.copy(clips = pr.clips.map { c ->
                    if (c.isCaption && c.trackId !in lockedIds) c.copy(startMs = (c.startMs + delta).coerceAtLeast(0L)) else c
                })
            }
            return ok("Shifted ${unlockedCaps.size} caption(s) by ${delta}ms")
        }
        "playhead.next" -> {
            val edges = state.project.clips.flatMap { listOf(it.startMs, it.endMs) }
                .filter { it > state.playheadMs }.distinct().sorted()
            val target = edges.firstOrNull() ?: state.project.durationMs
            setState(state.copy(playheadMs = target)); emit(); host.requestSeek(target)
            return ok("Playhead ${target}ms")
        }
        "playhead.prev" -> {
            val edges = (state.project.clips.flatMap { listOf(it.startMs, it.endMs) } + 0L)
                .filter { it < state.playheadMs }.distinct().sorted()
            val target = edges.lastOrNull() ?: 0L
            setState(state.copy(playheadMs = target)); emit(); host.requestSeek(target)
            return ok("Playhead ${target}ms")
        }
    }
    return null
}
