package com.jadoonstudio.x.agents

import com.jadoonstudio.x.core.ClipKind
import com.jadoonstudio.x.core.Project

/** Deterministic FREE brains, part 1. Every line is a valid registry command. */
internal fun localBrain1(role: String, intent: String, p: Project, sel: String?): List<String>? {
    val t = intent.lowercase()
    val vids = p.videoSequence()
    when (role) {
        "director" -> {
            val out = mutableListOf<String>()
            if (vids.size > 1) out.add("timeline.ripple")
            if (t.contains("vertical") || t.contains("tiktok") || t.contains("reel") || t.contains("short")) out.add("project.ratio ratio=9:16")
            val lut = moodLut(t) ?: "cinema"
            vids.forEach { out.add("clip.color id=${it.id} lut=$lut contrast=1.05") }
            vids.firstOrNull()?.let { out.add("clip.fade id=${it.id} dir=in dur=500") }
            vids.lastOrNull()?.let { out.add("clip.fade id=${it.id} dir=out dur=700") }
            if (p.clips.none { it.kind == ClipKind.TEXT } && vids.isNotEmpty()) {
                val title = (intent.ifBlank { p.name }).take(42).replace("\"", "'")
                out.add("clip.add kind=text text=\"$title\" start=0 dur=2500 name=Title")
                out.add("clip.text name=Title size=34 bold=true color=#FFFFFF bg=#000000")
            }
            p.meta["script"]?.let { out.add("captions.script text=\"${it.replace("\n", "\\n").replace("\"", "'")}\"") }
            p.clips.filter { it.kind == ClipKind.AUDIO }.forEach { out.add("clip.volume id=${it.id} v=0.35") }
            return out
        }
        "scriptwriter" -> {
            val topic = intent.ifBlank { p.name }.trim().replace("\"", "'")
            val lines = listOf(
                "Stop scrolling — this is $topic",
                "Here is the part nobody tells you",
                "Watch what happens next",
                "That is why $topic matters",
                "Follow for more like this"
            )
            val script = lines.joinToString("\\n")
            return listOf(
                "project.meta key=title value=\"$topic\"",
                "project.meta key=script value=\"$script\"",
                "captions.script text=\"$script\"",
                "captions.style size=24 bold=true color=#FFFFFF bg=#000000"
            )
        }
        "storyboard" -> {
            val n = maxOf(3, vids.size)
            val total = if (p.durationMs > 0) p.durationMs else 12000L
            val span = total / n
            return (0 until n).map { i ->
                "clip.add kind=text text=\"Scene ${i + 1}\" start=${i * span} dur=${minOf(span, 1800L)} size=18 color=#F59E0B name=\"Scene ${i + 1}\""
            }
        }
        "cutter" -> {
            val out = mutableListOf<String>()
            if (vids.size > 1) out.add("timeline.ripple")
            val every = Regex("""(\d+(?:\.\d+)?)\s*s""").find(t)?.groupValues?.get(1)?.toFloatOrNull()
            val threshold = ((every ?: 8f) * 1000f).toLong().coerceAtLeast(1500L)
            var splits = 0
            for (v in vids) {
                var at = v.startMs + threshold
                while (at < v.endMs - 800 && splits < 12) {
                    out.add("clip.split id=${v.id} at=$at")
                    at += threshold
                    splits++
                }
            }
            return out
        }
        "colorist" -> {
            val lut = moodLut(t) ?: "cinema"
            val targets = if (sel != null && p.clip(sel)?.kind == ClipKind.VIDEO) listOfNotNull(p.clip(sel)) else vids
            return targets.map { "clip.color id=${it.id} lut=$lut contrast=1.05" }
        }
        "motion" -> {
            val targets = if (sel != null && p.clip(sel) != null) listOfNotNull(p.clip(sel)) else vids
            val out = mutableListOf<String>()
            for (c in targets) {
                if (t.contains("ken burns") || t.contains("zoom") || t.contains("push")) {
                    out.add("kf.clear id=${c.id}")
                    out.add("kf.add id=${c.id} at=0 scale=1")
                    out.add("kf.add id=${c.id} at=${c.durationMs} scale=1.15")
                    out.add("kf.easing id=${c.id} preset=smooth")
                } else {
                    out.add("clip.fade id=${c.id} dir=in dur=500")
                    out.add("clip.fade id=${c.id} dir=out dur=500")
                    if (t.contains("pop") || t.contains("bounce")) out.add("kf.easing id=${c.id} preset=overshoot")
                }
            }
            return out
        }
        "typography" -> {
            val color = when {
                t.contains("yellow") || t.contains("gold") -> "#FFD700"
                t.contains("cyan") -> "#22D3EE"
                t.contains("amber") || t.contains("orange") -> "#F59E0B"
                else -> "#FFFFFF"
            }
            val texts = p.clips.filter { it.kind == ClipKind.TEXT }
            val out = mutableListOf<String>()
            if (texts.isEmpty()) {
                val title = (intent.ifBlank { p.name }).take(42).replace("\"", "'")
                out.add("clip.add kind=text text=\"$title\" start=0 dur=2500 name=Title")
            }
            out.add("captions.style size=24 bold=true color=$color bg=#000000")
                texts.filter { !it.isCaption && !it.name.startsWith("Caption") }.forEach {
                out.add("clip.text id=${it.id} size=34 bold=true color=$color bg=#000000")
            }
            return out
        }
    }
    return null
}

internal fun moodLut(t: String): String? = when {
    t.contains("teal") || t.contains("blockbuster") || t.contains("orange") -> "teal-orange"
    t.contains("moody") || t.contains("dark") -> "moody"
    t.contains("noir") || t.contains("black and white") || t.contains("monochrome") -> "noir"
    t.contains("vintage") || t.contains("retro") -> "vintage"
    t.contains("sepia") -> "sepia"
    t.contains("warm") || t.contains("cozy") -> "warm"
    t.contains("golden") || t.contains("sunset") -> "gold"
    t.contains("cold") || t.contains("icy") || t.contains("arctic") -> "arctic"
    t.contains("vibrant") || t.contains("colorful") -> "vibrant"
    t.contains("punchy") || t.contains("pop") -> "pop"
    t.contains("pastel") || t.contains("soft") -> "pastel"
    t.contains("faded") -> "faded"
    t.contains("neon") || t.contains("night") -> "neon"
    t.contains("cyber") -> "cyber"
    t.contains("dream") -> "dream"
    t.contains("horror") || t.contains("scary") -> "horror"
    t.contains("dramatic") || t.contains("drama") -> "drama"
    t.contains("cinema") || t.contains("film") || t.contains("movie") -> "cinema"
    t.contains("clean") || t.contains("bright") -> "clean"
    else -> null
}
