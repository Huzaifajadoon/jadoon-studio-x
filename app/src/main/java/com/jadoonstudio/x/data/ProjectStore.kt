package com.jadoonstudio.x.data

import android.content.Context
import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.ProjectCodec
import java.io.File
import java.io.FileOutputStream

class ProjectStore(context: Context) {
    data class Entry(val id: String, val name: String, val updatedAt: Long, val clips: Int)
    private val dir = File(context.filesDir, "projects").apply { mkdirs() }

    fun save(project: Project): String {
        val json = ProjectCodec.encode(project)
        val tmp = File(dir, "${project.id}.tmp")
        val dest = File(dir, "${project.id}.json")
        val bak = File(dir, "${project.id}.json.bak")
        FileOutputStream(tmp).use { fos ->
            fos.write(json.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        if (dest.exists()) {
            runCatching {
                if (bak.exists()) bak.delete()
                dest.copyTo(bak, overwrite = true)
            }
        }
        if (!tmp.renameTo(dest)) {
            try {
                tmp.copyTo(dest, overwrite = true)
            } catch (e: Exception) {
                if (bak.exists()) runCatching { bak.copyTo(dest, overwrite = true) }
                throw e
            } finally {
                tmp.delete()
            }
        }
        return project.id
    }

    fun load(id: String): Project? {
        val f = File(dir, "$id.json")
        if (!f.exists()) return null
        return try { ProjectCodec.decode(f.readText()) } catch (e: Exception) {
            runCatching { f.renameTo(File(dir, "$id.json.bad")) }
            null
        }
    }

    fun delete(id: String): Boolean {
        val a = File(dir, "$id.json").let { it.exists() && it.delete() }
        val b = File(dir, "$id.json.bad").let { it.exists() && it.delete() }
        val c = File(dir, "$id.json.bak").let { it.exists() && it.delete() }
        return a || b || c
    }

    fun list(): List<Entry> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { f ->
                try {
                    val p = ProjectCodec.decode(f.readText())
                    Entry(p.id, p.name, f.lastModified(), p.clips.size)
                } catch (e: Exception) { null }
            }.sortedByDescending { it.updatedAt }

    fun recoverable(): List<String> =
        (dir.listFiles { f -> f.name.endsWith(".json.bad") } ?: emptyArray())
            .map { it.name.removeSuffix(".json.bad") }

    fun recoverProject(id: String): Project? {
        val bak = File(dir, "$id.json.bak")
        if (!bak.exists()) return null
        return runCatching { ProjectCodec.decode(bak.readText()).also { save(it) } }.getOrNull()
    }
}
