package com.jadoonstudio.x.core

private val MOODS = linkedMapOf(
    "black and white" to "noir", "black & white" to "noir", "monochrome" to "noir", "noir" to "noir", "grayscale" to "noir",
    "cinematic" to "cinema", "movie" to "cinema", "film" to "cinema",
    "moody" to "moody", "dramatic" to "drama",
    "warm" to "warm", "cozy" to "warm", "golden" to "gold", "sunset" to "sunset",
    "cold" to "cold", "arctic" to "arctic", "icy" to "arctic",
    "vintage" to "vintage", "retro" to "vintage", "sepia" to "sepia",
    "vibrant" to "vibrant", "colorful" to "vibrant", "punchy" to "pop",
    "pastel" to "pastel", "faded" to "faded", "matte" to "matte",
    "teal" to "teal-orange", "blockbuster" to "teal-orange",
    "neon" to "neon", "cyberpunk" to "cyber", "cyber" to "cyber",
    "dreamy" to "dream", "horror" to "horror", "scary" to "horror",
    "night" to "night", "ocean" to "ocean", "underwater" to "ocean",
    "forest" to "forest", "nature" to "forest", "desert" to "desert",
    "bright" to "clean", "bleach" to "bleach"
)

internal fun NaturalLanguage.nlExtra(t: String, input: String, state: EditorState, selArg: String, time: Long?, n: Float?): List<String>? {
    when {
        t.startsWith("add title") || t.startsWith("add text") || t.startsWith("add a title") || t.startsWith("add a text") || t.startsWith("write ") -> {
            val text = input.trim().substringAfter(' ').let { rest ->
                rest.removePrefix("a ").removePrefix("title ").removePrefix("text ").removePrefix("title").removePrefix("text").trim().trim('"')
            }
            return listOf("clip.add kind=text text=\"$text\" dur=${time ?: 3000L} start=${state.playheadMs}")
        }
        t.startsWith("add shape") || t.startsWith("add a box") || t.startsWith("add box") ->
            return listOf("clip.add kind=shape dur=${time ?: 3000L} start=${state.playheadMs}")
        t.contains("rename") -> {
            val name = input.trim().substringAfter("rename", "").removePrefix("this").removePrefix("it").removePrefix("to").trim().trim('"')
            if (name.isNotBlank()) return listOf(if (t.contains("project")) "project.rename name=\"$name\"" else "clip.name$selArg name=\"$name\"")
        }
        t.contains("change the text") || t.contains("change text") || t.startsWith("say ") -> {
            val body = input.trim().replace(Regex("(?i)^(change (the )?text( to)?|say)\\s*"), "").trim().trim('"')
            if (body.isNotBlank()) return listOf("clip.text$selArg text=\"$body\"")
        }
        t.contains("bigger text") || t.contains("larger text") -> return listOf("clip.text$selArg size=36")
        t.contains("smaller text") -> return listOf("clip.text$selArg size=18")
        t.contains("bold") && t.contains("off") -> return listOf("clip.text$selArg bold=false")
        t.contains("bold") -> return listOf("clip.text$selArg bold=true")

        t.contains("new track") || t.contains("add track") || t.contains("add a track") ->
            return listOf("track.add audio=${t.contains("audio") || t.contains("sound") || t.contains("music")}")
        t.contains("hide track") -> return listOf("track.toggle id=${Regex("""[A-Z]\d""").find(input)?.value ?: "L1"}")
        t.contains("lock track") -> return listOf("track.lock id=${Regex("""[A-Z]\d""").find(input)?.value ?: "V1"} on=true")

        t.contains("go to the beginning") || t.contains("go to start") || t.contains("rewind") -> return listOf("playhead.seek ms=0")
        t.contains("go to the end") || t.contains("go to end") -> return listOf("playhead.seek ms=${state.project.durationMs}")
        (t.contains("go to") || t.contains("seek") || t.contains("jump to")) && time != null -> return listOf("playhead.seek ms=$time")
        t.contains("forward") && time != null -> return listOf("playhead.nudge ms=$time")
        t.contains("back") && time != null && !t.contains("go back") -> return listOf("playhead.nudge ms=-$time")

        t.contains("zoom in") && t.contains("timeline") -> return listOf("view.zoom v=${state.timelineZoom * 1.4f}")
        t.contains("zoom out") && t.contains("timeline") -> return listOf("view.zoom v=${state.timelineZoom / 1.4f}")

        t.contains("save") && t.contains("project") -> return listOf("project.save")
        t.contains("new project") -> {
            val name = input.trim().substringAfter("project", "").trim().trim('"').ifBlank { "Untitled" }
            return listOf("project.new name=\"$name\"")
        }
        t.contains("export") || t.contains("render") || t.contains("save video") || t.contains("make mp4") -> {
            val h = when {
                t.contains("4k") || t.contains("2160") -> 2160
                t.contains("720") -> 720
                t.contains("480") -> 480
                else -> 1080
            }
            val fps = if (t.contains("60")) 60 else 30
            return listOf("export.video height=$h fps=$fps")
        }
        t.contains("thumbnail") || t.contains("save frame") || t.contains("screenshot") ->
            return listOf("export.frame ms=${time ?: state.playheadMs}")
        t.contains("export captions") || t.contains("export srt") || t.contains("save subtitles") -> return listOf("export.srt")

        t.contains("caption") && (t.contains("style") || t.contains("yellow")) ->
            return listOf("captions.style color=#FFD700 size=26 bold=true bg=#000000")
        t.contains("add captions") || t.contains("add subtitles") -> {
            val body = input.trim().replace(Regex("(?i)^(add )?(captions|subtitles)\\s*:?\\s*"), "")
            if (body.isNotBlank()) return listOf("captions.script text=\"${body.replace("\n", "\\n")}\"")
            return listOf("agent.run captions auto captions for this edit")
        }

        t.contains("record macro") || t.contains("start recording") -> {
            val name = input.trim().substringAfterLast(" ").trim('"').ifBlank { "My Macro" }
            return listOf("macro.record name=\"$name\"")
        }
        t.contains("stop recording") || t.contains("save macro") -> return listOf("macro.stop")
        t.contains("run macro") -> {
            val name = input.trim().substringAfter("macro", "").trim().trim('"')
            return listOf("macro.run name=\"$name\"")
        }

        t.contains("help") || t.contains("what can you do") || t.contains("commands") -> return listOf("help.list")
        t.contains("agents") && (t.contains("list") || t.contains("show") || t.contains("who")) -> return listOf("agent.list")
        t.contains("auto edit") || t.contains("edit it for me") || t.contains("do it all") || t.contains("make it great") ->
            return listOf("agent.auto ${input.trim()}")
    }

    for ((word, lut) in MOODS) {
        if (t.contains(word)) {
            val targets = if (state.selectedClipId != null && state.selected?.kind == ClipKind.VIDEO) listOf(state.selectedClipId!!)
            else state.project.videoSequence().map { it.id }
            if (targets.isEmpty()) return listOf("agent.run colorist $t")
            return targets.map { "clip.color id=$it lut=$lut" }
        }
    }
    if (t.contains("make it") || t.contains("make this") || t.contains("improve") || t.contains("better")) {
        return listOf("agent.auto ${input.trim()}")
    }
    return null
}
