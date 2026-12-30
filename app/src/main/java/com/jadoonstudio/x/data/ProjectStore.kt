package com.jadoonstudio.x.data

import android.content.Context
import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.ProjectCodec
import java.io.File

/**
 * Project JSON persistence in internal storage. Corrupt files are kept as
 * .bad (recoverable by hand) and never crash the list/load paths.
 */
class ProjectStore(context: Context) {

    data class Entry(val id: String, val name: String, val updatedAt: Long, val clips: Int)

    private val dir = File(context.filesDir, "projects").apply { mkdirs() }

    fun save(project: Project): String {
        val json = ProjectCodec.encode(project)
        val tmp = File(dir, "${project.id}.tmp")
        tmp.writeText(json)
        val dest = File(dir, "${project.id}.json")
        if (!tmp.renameTo(dest)) {
            dest.writeText(json)
            tmp.delete()
        }
        return project.id
    }

    fun load(id: String): Project? {
        val f = File(dir, "$id.json")
        if (!f.exists()) return null
        return try {
            ProjectCodec.decode(f.readText())
        } catch (e: Exception) {
            runCatching { f.renameTo(File(dir, "$id.json.bad")) }
            null
        }
    }

    fun delete(id: String): Boolean {
        val f = File(dir, "$id.json")
        val bad = File(dir, "$id.json.bad")
        val a = f.exists() && f.delete()
        val b = bad.exists() && bad.delete()
        return a || b
    }

    fun list(): List<Entry> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { f ->
                try {
                    val p = ProjectCodec.decode(f.readText())
                    Entry(p.id, p.name, f.lastModified(), p.clips.size)
                } catch (e: Exception) {
                    null // corrupt entries are skipped, file preserved for recovery
                }
            }
            .sortedByDescending { it.updatedAt }

    /** Corrupt projects kept aside; returns their ids for diagnostics. */
    fun recoverable(): List<String> =
        (dir.listFiles { f -> f.name.endsWith(".json.bad") } ?: emptyArray())
            .map { it.name.removeSuffix(".json.bad") }
}
