package com.jadoonstudio.x.core

/**
 * FREE, fully offline natural-language → command translator. No key, no
 * network, no login. Commands are always preferred; this turns plain speech
 * ("split at 5 seconds", "make it vertical", "fade in") into the exact same
 * command lines the palette and agents use. Rules part 2: NlExtra.kt.
 */
object NaturalLanguage {

    private val TIME_WORD = Regex("""(\d+(?:\.\d+)?)\s*(ms|milliseconds?|s|sec|secs|seconds?|m|min|mins|minutes?)\b""")
    private val TIME_COLON = Regex("""\b(\d{1,2}:\d{2}(?::\d{2})?(?:\.\d+)?)\b""")
    private val NUM = Regex("""-?\d+(?:\.\d+)?""")

    fun timeMs(text: String): Long? {
        TIME_COLON.find(text)?.let { m -> parseMs(m.groupValues[1])?.let { return it } }
        TIME_WORD.find(text)?.let { m ->
            val v = m.groupValues[1].toFloatOrNull() ?: return@let
            val unit = m.groupValues[2]
            return when {
                unit.startsWith("ms") || unit.startsWith("milli") -> v.toLong()
                unit.startsWith("m") && !unit.startsWith("s") -> (v * 60000f).toLong()
                else -> (v * 1000f).toLong()
            }
        }
        return null
    }

    internal fun num(text: String): Float? = NUM.find(text)?.value?.toFloatOrNull()

    /** Returns command lines; empty = could not understand (caller shows help). */
    fun translate(input: String, state: EditorState): List<String> {
        val t = input.trim().lowercase().removePrefix("please ").removePrefix("can you ").removePrefix("hey ")
        if (t.isEmpty()) return emptyList()
        CommandParser.parse(t)?.let { if (CommandRegistry.isValid(it.verb)) return listOf(t) }
        val selArg = state.selectedClipId?.let { " id=$it" } ?: ""
        val time = timeMs(t)
        val n = num(t)
        return nlCore(t, state, selArg, time, n) ?: nlExtra(t, input, state, selArg, time, n) ?: emptyList()
    }
}

internal fun NaturalLanguage.nlCore(t: String, state: EditorState, selArg: String, time: Long?, n: Float?): List<String>? {
    when {
        t == "undo" || t.contains("undo") || t.contains("go back") -> return listOf("undo")
        t == "redo" || t.contains("redo") -> return listOf("redo")
        t == "play" || t.contains("start playing") || t.contains("play it") || t == "resume" -> return listOf("play")
        t == "pause" || t == "stop" || t.contains("pause it") || t.contains("stop playing") -> return listOf("pause")

        t.contains("split") || t.contains("cut here") || t.contains("slice") ->
            return listOf(if (time != null) "clip.split at=$time" else "clip.split")
        t.contains("delete") || t.contains("remove this") || t.contains("remove it") || t == "remove" ->
            return listOf("clip.delete$selArg")
        t.contains("duplicate") || t.contains("make a copy") || t.contains("clone") ->
            return listOf("clip.duplicate$selArg")
        t.contains("ripple") || t.contains("close the gaps") || t.contains("close gaps") || t.contains("remove gaps") ->
            return listOf("timeline.ripple")

        t.contains("vertical") || t.contains("portrait") || t.contains("tiktok") || t.contains("reels") || t.contains("shorts") || t.contains("9:16") ->
            return listOf("project.ratio ratio=9:16")
        t.contains("horizontal") || t.contains("landscape") || t.contains("widescreen") || t.contains("youtube") || t.contains("16:9") ->
            return listOf("project.ratio ratio=16:9")
        t.contains("square") || t.contains("1:1") -> return listOf("project.ratio ratio=1:1")
        t.contains("instagram post") || t.contains("4:5") -> return listOf("project.ratio ratio=4:5")

        t.contains("slow motion") || t.contains("slow-mo") || t.contains("slowmo") ->
            return listOf("clip.speed$selArg v=${n ?: 0.5f}")
        t.contains("half speed") -> return listOf("clip.speed$selArg v=0.5")
        t.contains("normal speed") -> return listOf("clip.speed$selArg v=1")
        t.contains("speed") || t.contains("faster") -> {
            val v = n ?: if (t.contains("half")) 0.5f else if (t.contains("double") || t.contains("twice")) 2f else 1.5f
            return listOf("clip.speed$selArg v=$v")
        }

        t.contains("unmute") || t.contains("un-mute") -> return listOf("clip.mute$selArg on=false")
        t.contains("mute") || t.contains("silence it") -> return listOf("clip.mute$selArg on=true")
        t.contains("louder") || t.contains("volume up") -> return listOf("clip.volume$selArg v=1.5")
        t.contains("quieter") || t.contains("volume down") || t.contains("softer") -> return listOf("clip.volume$selArg v=0.6")
        t.contains("volume") && n != null -> return listOf("clip.volume$selArg v=${if (n > 2f) n / 100f else n}")

        t.contains("fade in") -> return listOf("clip.fade$selArg dir=in dur=${time ?: 600L}")
        t.contains("fade out") -> return listOf("clip.fade$selArg dir=out dur=${time ?: 600L}")
        t.contains("ken burns") || t.contains("slow zoom") -> return listOf(
            "kf.clear$selArg",
            "kf.add$selArg at=0 scale=1",
            "kf.add$selArg at=${state.selected?.durationMs ?: 4000L} scale=1.15",
            "kf.easing$selArg preset=smooth"
        )
        t.contains("remove keyframes") || t.contains("clear keyframes") || t.contains("clear motion") ->
            return listOf("kf.clear$selArg")
        t.contains("bounce") || t.contains("overshoot") -> return listOf("kf.easing$selArg preset=overshoot")
        t.contains("snappy") -> return listOf("kf.easing$selArg preset=snappy")
        t.contains("smooth motion") || t.contains("smooth it") -> return listOf("kf.easing$selArg preset=smooth")

        t.contains("rotate") && n != null -> return listOf("clip.transform$selArg rot=$n")
        t.contains("flip") && t.contains("horizontal") -> return listOf("clip.transform$selArg fliph=true")
        t.contains("flip") -> return listOf("clip.transform$selArg flipv=true")
        t.contains("bigger") || t.contains("zoom in") || t.contains("scale up") ->
            return listOf("clip.transform$selArg scale=${n ?: 1.25f}")
        t.contains("smaller") || t.contains("scale down") || t.contains("shrink") ->
            return listOf("clip.transform$selArg scale=${n ?: 0.8f}")
        t.contains("move left") -> return listOf("clip.transform$selArg x=-0.2")
        t.contains("move right") -> return listOf("clip.transform$selArg x=0.2")
        t.contains("move up") -> return listOf("clip.transform$selArg y=-0.2")
        t.contains("move down") -> return listOf("clip.transform$selArg y=0.2")
        t.contains("center it") || t.contains("center this") -> return listOf("clip.transform$selArg x=0 y=0")
        t.contains("transparent") || t.contains("opacity") ->
            return listOf("clip.transform$selArg opacity=${n?.let { if (it > 1f) it / 100f else it } ?: 0.5f}")

        t.contains("brighter") || t.contains("brightness up") -> return listOf("clip.color$selArg brightness=1.2")
        t.contains("darker") || t.contains("brightness down") -> return listOf("clip.color$selArg brightness=0.8")
        t.contains("more contrast") || t.contains("add contrast") -> return listOf("clip.color$selArg contrast=1.2")
        t.contains("less contrast") -> return listOf("clip.color$selArg contrast=0.85")
        t.contains("more saturated") || t.contains("more saturation") -> return listOf("clip.color$selArg saturation=1.3")
        t.contains("less saturated") || t.contains("desaturate") -> return listOf("clip.color$selArg saturation=0.6")
        t.contains("reset color") || t.contains("original color") ->
            return listOf("clip.color$selArg lut=none brightness=1 contrast=1 saturation=1")

        t.contains("crop") -> {
            val v = n ?: 10f
            return listOf("clip.crop$selArg l=$v r=$v")
        }
    }
    return null
}
