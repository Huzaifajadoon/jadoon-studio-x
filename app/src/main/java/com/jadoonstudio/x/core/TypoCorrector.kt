package com.jadoonstudio.x.core

import kotlin.math.min

/**
 * Silent fallback engine that corrects typos and maps short command aliases
 * into exact [CommandRegistry] commands.
 *
 * CRITICAL CONTRACT: Exact valid commands NEVER invoke this class — it runs
 * strictly as a fallback when a user mistypes a command or uses shorthand.
 */
object TypoCorrector {

    private val VERB_ALIASES: Map<String, String> = mapOf(
        "split" to "clip.split",
        "splitall" to "clip.split_all",
        "cut" to "clip.split",
        "razor" to "clip.split",
        "trimleft" to "clip.trim_left",
        "trimright" to "clip.trim_right",
        "delete" to "clip.delete",
        "del" to "clip.delete",
        "dup" to "clip.duplicate",
        "duplicate" to "clip.duplicate",
        "rename" to "clip.name",
        "reset" to "clip.reset",
        "speed" to "clip.speed",
        "slowmo" to "clip.speed",
        "vol" to "clip.volume",
        "volume" to "clip.volume",
        "mute" to "clip.mute",
        "crop" to "clip.crop",
        "mask" to "clip.mask",
        "blend" to "clip.blend",
        "shape" to "clip.shape",
        "lut" to "clip.color",
        "color" to "clip.color",
        "grade" to "clip.color",
        "fx" to "clip.fx",
        "vfx" to "clip.vfx",
        "chroma" to "clip.chroma",
        "greenscreen" to "clip.chroma",
        "transition" to "clip.transition",
        "tr" to "clip.transition",
        "anim" to "clip.anim",
        "fade" to "clip.fade",
        "fadein" to "clip.fade",
        "fadeout" to "clip.fade",
        "text" to "clip.text",
        "font" to "clip.text",
        "ratio" to "project.ratio",
        "bg" to "project.bg",
        "fps" to "project.fps",
        "save" to "project.save",
        "ripple" to "timeline.ripple",
        "snap" to "timeline.snap",
        "beats" to "timeline.beats",
        "marker" to "marker.add",
        "eq" to "audio.eq",
        "pan" to "audio.pan",
        "duck" to "audio.duck",
        "normalize" to "audio.normalize",
        "isolate" to "audio.isolate",
        "sfx" to "sfx.add",
        "merge" to "clip.group",
        "group" to "clip.group",
        "unmerge" to "clip.ungroup",
        "ungroup" to "clip.ungroup",
        "extract" to "clip.extract_audio",
        "keyframe" to "kf.add",
        "kf" to "kf.add",
        "easing" to "kf.easing",
        "zoom" to "view.zoom",
        "seek" to "playhead.seek",
        "export" to "export.video"
    )

    private val ARG_TYPOS: Map<String, String> = mapOf(
        "birghtness" to "brightness", "brighness" to "brightness", "bright" to "brightness",
        "contrsat" to "contrast", "conrast" to "contrast",
        "saturaion" to "saturation", "sat" to "saturation",
        "opcity" to "opacity", "opactiy" to "opacity", "alpha" to "opacity",
        "scael" to "scale", "sacle" to "scale",
        "ratation" to "rot", "rotate" to "rot", "rotation" to "rot",
        "volum" to "v", "spead" to "v",
        "colr" to "color", "colour" to "color",
        "feaher" to "feather", "raduis" to "radius",
        "vig" to "vignette", "vignete" to "vignette",
        "duraton" to "dur", "duartion" to "dur",
        "preste" to "preset", "presat" to "preset"
    )

    /**
     * Returns a corrected command string if the input is a typo or shorthand
     * alias, or null if no confident repair is found.
     */
    fun repair(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsed = CommandParser.parse(trimmed) ?: return null
        // Exact valid commands must bypass completely.
        if (CommandRegistry.isValid(parsed.verb)) return null

        val rest = trimmed.substringAfter(parsed.verb, "").trim()
        val fixedRest = fixArgTypos(rest)

        // 1. Direct shorthand alias match
        VERB_ALIASES[parsed.verb]?.let { target ->
            val extra = when (parsed.verb) {
                "fadein" -> if (fixedRest.isBlank()) "dir=in" else "dir=in dur=$fixedRest"
                "fadeout" -> if (fixedRest.isBlank()) "dir=out" else "dir=out dur=$fixedRest"
                "lut" -> if (!fixedRest.contains("=")) "lut=$fixedRest" else fixedRest
                "ratio" -> if (!fixedRest.contains("=")) "ratio=$fixedRest" else fixedRest
                "bg" -> if (!fixedRest.contains("=")) "hex=$fixedRest" else fixedRest
                "fps", "speed", "slowmo", "vol", "volume", "pan", "zoom" ->
                    if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "v=$fixedRest" else fixedRest
                "sfx", "fx" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "preset=$fixedRest" else fixedRest
                "mask" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "shape=$fixedRest" else fixedRest
                "blend", "isolate" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "mode=$fixedRest" else fixedRest
                "anim" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "anim=$fixedRest" else fixedRest
                "easing" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "preset=$fixedRest" else fixedRest
                "seek" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "ms=$fixedRest" else fixedRest
                "snap" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "on=$fixedRest" else fixedRest
                "font" -> if (!fixedRest.contains("=") && fixedRest.isNotBlank()) "font=$fixedRest" else fixedRest
                else -> fixedRest
            }
            return "$target $extra".trim()
        }

        // 2. Fuzzy Levenshtein match against all registry command verbs
        val best = CommandRegistry.specs
            .map { it.id to levenshtein(parsed.verb, it.id) }
            .minByOrNull { it.second } ?: return null
                    val maxDist = if (parsed.verb.length <= 5) 1 else 3
        val suffixOk = if (parsed.verb.contains('.') && best.first.contains('.')) {
            val inSub = parsed.verb.substringAfter('.')
            val tgtSub = best.first.substringAfter('.')
            val subDist = levenshtein(inSub, tgtSub)
            subDist <= 2 && subDist < maxOf(inSub.length, tgtSub.length)
        } else true
        if (best.second <= maxDist && suffixOk) {
            return "${best.first} $fixedRest".trim()
        }
        // 3. Fuzzy match against shorthand alias keys
        val bestAlias = VERB_ALIASES.keys
            .map { it to levenshtein(parsed.verb, it) }
            .minByOrNull { it.second } ?: return null
        if (bestAlias.second <= 2 && bestAlias.first.length >= 4) {
            val target = VERB_ALIASES.getValue(bestAlias.first)
            return "$target $fixedRest".trim()
        }

        return null
    }

    private fun fixArgTypos(rest: String): String {
        if (rest.isBlank() || !rest.contains("=")) return rest
        val regex = Regex("""\b([a-zA-Z]+)=""")
        return regex.replace(rest) { m ->
            val key = m.groupValues[1].lowercase()
            "${ARG_TYPOS[key] ?: m.groupValues[1]}="
        }
    }

    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, b.length + 1)
        }
        return prev[b.length]
    }
}
