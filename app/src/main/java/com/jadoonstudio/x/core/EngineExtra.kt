package com.jadoonstudio.x.core

/**
 * Additive verbs in the 99-command registry (64 EDITABLE mutating commands). Kept in its own file so
 * the original engine implementation files stay untouched; [Engine.dispatch]
 * consults this before clip/kf routing. Returns null for verbs it doesn't own.
 */
internal fun Engine.extraCmd(verb: String, p: Parsed): CmdResult? {
    when (verb) {
        "captions.shift" -> {
            val delta = p.l("ms", 0L)
            if (delta == 0L) return err("ms= required (non-zero delta, e.g. captions.shift ms=250)")
            val caps = state.project.clips.filter { it.isCaption || it.name.startsWith("Caption") }
            if (caps.isEmpty()) return err("no caption clips")
            mutate { pr ->
                pr.copy(clips = pr.clips.map { c ->
            if (c.isCaption || c.name.startsWith("Caption")) c.copy(startMs = (c.startMs + delta).coerceAtLeast(0L)) else c
                })
            }
            return ok("Shifted ${caps.size} captions by ${delta}ms")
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
