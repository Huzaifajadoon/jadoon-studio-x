package com.jadoonstudio.x.data

import com.jadoonstudio.x.core.Project
import com.jadoonstudio.x.core.ProjectCodec
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable ZIP Backup & Restore (.jdx.zip) — solves the #1 VN Video Editor
 * complaint (permanently lost local projects when switching phones or clearing data).
 * Stores full ProjectCodec v2 JSON (all 76 Clip fields + markers) + saved macros.
 */
object ProjectBackup {

    private const val ENTRY_PROJECT = "project.json"
    private const val ENTRY_MACROS = "macros.json"
    private const val ENTRY_MANIFEST = "media_manifest.json"

    data class RestoredBundle(
        val project: Project,
        val macros: Map<String, List<String>>
    )

    fun exportToFile(
        targetFile: File,
        project: Project,
        macros: Map<String, List<String>> = emptyMap()
    ): File {
        targetFile.parentFile?.mkdirs()
        ZipOutputStream(targetFile.outputStream().buffered()).use { zos ->
            writeEntry(zos, ENTRY_PROJECT, ProjectCodec.encode(project))
            if (macros.isNotEmpty()) {
                writeEntry(zos, ENTRY_MACROS, ProjectCodec.encodeMacros(macros))
            }
            val uris = project.clips.mapNotNull { it.uri?.takeIf(String::isNotBlank) }.distinct()
            if (uris.isNotEmpty()) {
                writeEntry(zos, ENTRY_MANIFEST, org.json.JSONArray(uris).toString())
            }
        }
        return targetFile
    }

    fun exportToBytes(
        project: Project,
        macros: Map<String, List<String>> = emptyMap()
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeEntry(zos, ENTRY_PROJECT, ProjectCodec.encode(project))
            if (macros.isNotEmpty()) {
                writeEntry(zos, ENTRY_MACROS, ProjectCodec.encodeMacros(macros))
            }
            val uris = project.clips.mapNotNull { it.uri?.takeIf(String::isNotBlank) }.distinct()
            if (uris.isNotEmpty()) {
                writeEntry(zos, ENTRY_MANIFEST, org.json.JSONArray(uris).toString())
            }
        }
        return baos.toByteArray()
    }

    fun restoreFromFile(zipFile: File): RestoredBundle =
        restoreFromBytes(zipFile.readBytes())

    fun restoreFromBytes(bytes: ByteArray): RestoredBundle {
        var projectJson: String? = null
        var macrosJson: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when (entry.name) {
                    ENTRY_PROJECT -> projectJson = zis.readBytes().toString(Charsets.UTF_8)
                    ENTRY_MACROS -> macrosJson = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val rawProject = projectJson ?: throw IllegalArgumentException("Backup ZIP is missing project.json")
        val project = ProjectCodec.decode(rawProject)
        val macros = macrosJson?.let { runCatching { ProjectCodec.decodeMacros(it) }.getOrDefault(emptyMap()) } ?: emptyMap()
        return RestoredBundle(project, macros)
    }

    private fun writeEntry(zos: ZipOutputStream, name: String, content: String) {
        val data = content.toByteArray(Charsets.UTF_8)
        zos.putNextEntry(ZipEntry(name))
        zos.write(data)
        zos.closeEntry()
    }
}

