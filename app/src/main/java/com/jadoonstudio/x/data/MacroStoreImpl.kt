package com.jadoonstudio.x.data

import android.content.Context
import com.jadoonstudio.x.core.MacroStore
import com.jadoonstudio.x.core.ProjectCodec
import java.io.File

/** Reusable editing scripts, persisted as JSON (survives restarts). */
class MacroStoreImpl(context: Context) : MacroStore {

    private val file = File(context.filesDir, "macros.json")
    private val cache = LinkedHashMap<String, List<String>>()

    init {
        if (file.exists()) {
            runCatching { cache.putAll(ProjectCodec.decodeMacros(file.readText())) }
        }
    }

    override fun all(): Map<String, List<String>> = LinkedHashMap(cache)

    override fun put(name: String, lines: List<String>) {
        cache[name] = lines
        persist()
    }

    override fun delete(name: String) {
        cache.remove(name)
        persist()
    }

    private fun persist() {
        runCatching { file.writeText(ProjectCodec.encodeMacros(cache)) }
    }
}
