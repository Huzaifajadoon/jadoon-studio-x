package com.jadoonstudio.x.data

import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.ProjectCodec
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ProjectBackup {
    private const val ENTRY_PROJECT = "project.json"
    private const val ENTRY_MACROS = "macros.json"
    private const val ENTRY_MANIFEST = "media_manifest.json"
    const val MAX_ENTRIES = 500
    const val MAX_ENTRY_BYTES = 50L * 1024L * 1024L
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 250L * 1024L * 1024L

    data class RestoredBundle(
        val project: Project,
        val macros: Map<String, List<String>>,
        val mediaManifest: List<String> = emptyList(),
        val originalProjectId: String = project.id
    )

    fun exportToFile(targetFile: File, project: Project, macros: Map<String, List<String>> = emptyMap()): File {
        targetFile.parentFile?.mkdirs()
        ZipOutputStream(targetFile.outputStream().buffered()).use { zos ->
            writeEntry(zos, ENTRY_PROJECT, ProjectCodec.encode(project))
            if (macros.isNotEmpty()) writeEntry(zos, ENTRY_MACROS, ProjectCodec.encodeMacros(macros))
            val uris = project.clips.mapNotNull { it.uri?.takeIf(String::isNotBlank) }.distinct()
            if (uris.isNotEmpty()) writeEntry(zos, ENTRY_MANIFEST, org.json.JSONArray(uris).toString())
        }
        return targetFile
    }

    fun exportToBytes(project: Project, macros: Map<String, List<String>> = emptyMap()): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeEntry(zos, ENTRY_PROJECT, ProjectCodec.encode(project))
            if (macros.isNotEmpty()) writeEntry(zos, ENTRY_MACROS, ProjectCodec.encodeMacros(macros))
            val uris = project.clips.mapNotNull { it.uri?.takeIf(String::isNotBlank) }.distinct()
            if (uris.isNotEmpty()) writeEntry(zos, ENTRY_MANIFEST, org.json.JSONArray(uris).toString())
        }
        return baos.toByteArray()
    }

    fun restoreFromFile(zipFile: File, assignFreshId: Boolean = true): RestoredBundle {
        require(zipFile.length() <= MAX_TOTAL_UNCOMPRESSED_BYTES) { "Backup archive exceeds maximum allowed size" }
        return zipFile.inputStream().buffered().use { restoreFromStream(it, assignFreshId) }
    }

    fun restoreFromBytes(bytes: ByteArray, assignFreshId: Boolean = true): RestoredBundle =
        restoreFromStream(ByteArrayInputStream(bytes), assignFreshId)

    fun restoreFromStream(input: InputStream, assignFreshId: Boolean = true): RestoredBundle {
        var projectJson: String? = null
        var macrosJson: String? = null
        var manifestJson: String? = null
        val seenEntries = mutableSetOf<String>()
        var totalUncompressed = 0L
        var entryCount = 0
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                require(entryCount <= MAX_ENTRIES) { "Backup ZIP contains too many entries (>$MAX_ENTRIES)" }
                val name = entry.name
                require(!name.contains("..") && !name.startsWith("/") && !name.startsWith("\\")) { "Unsafe ZIP entry: $name" }
                require(seenEntries.add(name)) { "Duplicate ZIP entry: $name" }
                if (!entry.isDirectory) {
                    val data = readEntryBounded(zis, name, MAX_ENTRY_BYTES)
                    totalUncompressed += data.size.toLong()
                    require(totalUncompressed <= MAX_TOTAL_UNCOMPRESSED_BYTES) { "ZIP decompressed size exceeds limit" }
                    when (name) {
                        ENTRY_PROJECT -> projectJson = data.toString(Charsets.UTF_8)
                        ENTRY_MACROS -> macrosJson = data.toString(Charsets.UTF_8)
                        ENTRY_MANIFEST -> manifestJson = data.toString(Charsets.UTF_8)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val rawProject = projectJson ?: throw IllegalArgumentException("Backup ZIP is missing project.json")
        val decoded = ProjectCodec.decode(rawProject)
        val safeProject = if (assignFreshId) decoded.copy(id = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis()) else decoded
        val macros = macrosJson?.let { runCatching { ProjectCodec.decodeMacros(it) }.getOrDefault(emptyMap()) } ?: emptyMap()
        val manifest = manifestJson?.let { raw ->
            runCatching {
                val arr = org.json.JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }.getOrDefault(emptyList())
        } ?: decoded.clips.mapNotNull { it.uri?.takeIf(String::isNotBlank) }.distinct()
        return RestoredBundle(safeProject, macros, manifest, decoded.id)
    }

    private fun readEntryBounded(zis: ZipInputStream, name: String, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var readTotal = 0L
        while (true) {
            val n = zis.read(buf)
            if (n <= 0) break
            readTotal += n.toLong()
            require(readTotal <= maxBytes) { "ZIP entry '$name' exceeds size limit" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun writeEntry(zos: ZipOutputStream, name: String, content: String) {
        val data = content.toByteArray(Charsets.UTF_8)
        zos.putNextEntry(ZipEntry(name))
        zos.write(data)
        zos.closeEntry()
    }
}
