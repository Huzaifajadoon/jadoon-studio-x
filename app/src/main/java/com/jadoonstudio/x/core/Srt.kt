package com.jadoonstudio.x.core

data class Cue(val index: Int, val startMs: Long, val endMs: Long, val text: String)

object Srt {
    private val TIME = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")

    fun parseTime(s: String): Long? {
        val m = TIME.find(s.trim()) ?: return null
        val (h, mnt, sec, ms) = m.destructured
        return h.toLong() * 3600000L + mnt.toLong() * 60000L + sec.toLong() * 1000L +
            ms.padEnd(3, '0').toLong()
    }

    fun formatTime(ms: Long): String {
        val v = ms.coerceAtLeast(0L)
        val h = v / 3600000L
        val m = (v % 3600000L) / 60000L
        val s = (v % 60000L) / 1000L
        val r = v % 1000L
        return "%02d:%02d:%02d,%03d".format(h, m, s, r)
    }

    fun parse(content: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        val blocks = content.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n"))
        var idx = 1
        for (block in blocks) {
            val lines = block.trim().lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            var ti = lines.indexOfFirst { it.contains("-->") }
            if (ti < 0) continue
            val parts = lines[ti].split("-->")
            if (parts.size < 2) continue
            val start = parseTime(parts[0]) ?: continue
            val end = parseTime(parts[1]) ?: continue
            if (end <= start) continue
            val text = lines.drop(ti + 1).joinToString("\n").trim()
            if (text.isEmpty()) continue
            cues.add(Cue(idx++, start, end, text))
        }
        return cues
    }

    fun serialize(cues: List<Cue>): String {
        val sb = StringBuilder()
        cues.sortedBy { it.startMs }.forEachIndexed { i, c ->
            sb.append(i + 1).append('\n')
            sb.append(formatTime(c.startMs)).append(" --> ").append(formatTime(c.endMs)).append('\n')
            sb.append(c.text.trim()).append("\n\n")
        }
        return sb.toString()
    }

    /** Distribute plain script lines evenly across [totalMs] as caption cues. */
    fun fromScript(script: String, totalMs: Long, leadInMs: Long = 0L): List<Cue> {
        val lines = script.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty() || totalMs <= leadInMs) return emptyList()
        val span = totalMs - leadInMs
        val each = span / lines.size
        return lines.mapIndexed { i, line ->
            Cue(i + 1, leadInMs + i * each, leadInMs + (i + 1) * each - 80L.coerceAtMost(each / 10), line)
        }
    }
}
