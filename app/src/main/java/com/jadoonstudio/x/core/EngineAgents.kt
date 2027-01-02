package com.jadoonstudio.x.core

/** agent.*, captions.*, export.*, view.*, help.* implementations. */
internal fun Engine.agentMiscCmd(verb: String, p: Parsed): CmdResult {
    val proj = state.project
    when (verb) {
        "agent.list" -> return ok(host.agentList())
        "agent.run" -> {
            var role = p.str("role")
            var intent = p.str("intent").ifBlank { p.positional }
            if (role.isBlank() && p.positional.isNotBlank()) {
                role = p.positional.substringBefore(' ')
                intent = p.positional.substringAfter(' ', "")
            }
            if (role.isBlank()) return err("role= required (agent.list)")
            host.agentRun(role.lowercase(), intent)
            return ok("Agent '$role' is thinking…")
        }
        "agent.auto" -> { host.agentAuto(p.positional); return ok("Director pipeline started…") }
        "agent.approve" -> { host.agentApprove(p.str("id", p.positional)); return ok("Approving plan…") }
        "agent.reject" -> { host.agentReject(p.str("id", p.positional)); return ok("Plan rejected") }

        "captions.import" -> {
            val content = p.str("content", p.positional)
            val cues = Srt.parse(content)
            val validCues = cues.filter { it.endMs > it.startMs }
            if (validCues.isEmpty()) return err("no valid SRT cues found")
            val track = p.str("track", "L1")
            val ex = state.project.track(track)
            if (ex != null && ex.locked) return err("track '${ex.id}' is locked")
            if (ex != null && ex.isAudio) return err("cannot place captions on audio track '${ex.id}'")
            val clips = validCues.map { cue ->
                Clip(
                    trackId = ensureTrack(track, ClipKind.TEXT), kind = ClipKind.TEXT,
                    name = "Caption ${cue.index}", startMs = cue.startMs,
                    durationMs = cue.endMs - cue.startMs, text = cue.text,
                    fontSizeSp = p.f("size", 22f), isCaption = true
                )
            }
            mutate { it.copy(clips = it.clips + clips) }
            return ok("Imported ${clips.size} captions")
        }
        "captions.script" -> {
            val text = p.str("text", p.positional).replace("\\n", "\n")
            val total = if (proj.durationMs > 0) proj.durationMs else 15000L
            val cues = Srt.fromScript(text, total)
            if (cues.isEmpty()) return err("script is empty")
            val track = p.str("track", "L1")
            val ex2 = state.project.track(track)
            if (ex2 != null && ex2.locked) return err("track '${ex2.id}' is locked")
            if (ex2 != null && ex2.isAudio) return err("cannot place captions on audio track '${ex2.id}'")
            val clips = cues.map { cue ->
                Clip(
                    trackId = ensureTrack(track, ClipKind.TEXT), kind = ClipKind.TEXT,
                    name = "Caption ${cue.index}", startMs = cue.startMs,
                    durationMs = cue.endMs - cue.startMs, text = cue.text,
                    fontSizeSp = p.f("size", 22f), isCaption = true
                )
            }
            mutate { it.copy(clips = it.clips + clips) }
            return ok("Spread ${clips.size} lines across ${total}ms")
        }
        "captions.style" -> {
            val caps = proj.clips.filter { it.isCaption }
            if (caps.isEmpty()) return err("no caption clips")
            mutate { pr ->
                pr.copy(clips = pr.clips.map { c ->
                        if (c.isCaption) c.copy(
                        textColorHex = p.str("color", c.textColorHex),
                        fontSizeSp = p.f("size", c.fontSizeSp),
                        bold = p.b("bold", c.bold),
                        bgColorHex = p.str("bg", c.bgColorHex)
                    ) else c
                })
            }
            return ok("Styled ${caps.size} captions")
        }

        "export.video" -> { host.exportVideo(p.i("height", 1080), p.i("fps", proj.fps)); return ok("Export started") }
        "export.srt" -> { host.exportSrt(); return ok("SRT export started") }
        "export.frame" -> { host.exportFrame(p.l("ms", state.playheadMs)); return ok("Frame export started") }
        "export.meta" -> { host.exportMeta(); return ok("Metadata export started") }

        "view.zoom" -> {
            setState(state.copy(timelineZoom = p.f("v", 1f).coerceIn(0.2f, 8f))); emit()
            return ok("Zoom ${state.timelineZoom}")
        }

        "help" -> {
            val spec = CommandRegistry.find(p.str("cmd", p.positional)) ?: return err("unknown command")
            return ok("${spec.id} — ${spec.summary}\nargs: ${spec.args.ifBlank { "(none)" }}\nexample: ${spec.example}")
        }
        "help.list" -> return ok(CommandRegistry.specs.joinToString("\n") { "${it.id} — ${it.summary}" })

        else -> {
            val near = CommandRegistry.specs.filter { it.id.startsWith(verb.substringBefore('.')) }.take(4).joinToString(", ") { it.id }
            return err("unknown command '$verb'${if (near.isNotBlank()) " — did you mean: $near?" else ""}")
        }
    }
}
