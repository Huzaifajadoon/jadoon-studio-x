package com.jadoonstudio.x.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.agents.Agents
import com.jadoonstudio.x.core.Catalogs
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.data.ProjectBackup
import java.text.DateFormat
import java.util.Date

/** Clean, uncluttered Purple-Glass zero-login Hub synced with hzf-tv's aesthetic. */
@Composable
fun HubScreen(vm: StudioViewModel, onOpenStudio: () -> Unit, onSettings: () -> Unit, onPalette: () -> Unit) {
    val context = LocalContext.current
    val projects by vm.projectList.collectAsState()
    var deleteTarget by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            if (vm.editorState.value.project.clips.isEmpty()) vm.execute("project.new")
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                vm.execute("import.media uri=\"$uri\"")
            }
            vm.execute("timeline.ripple")
            onOpenStudio()
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val active = vm.editorState.value.project
                val target = if (active.clips.isNotEmpty() || projects.isEmpty()) active
                else vm.projectStore.load(projects.first().id) ?: active
                val bytes = ProjectBackup.exportToBytes(target, vm.macroStore.all())
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Could not open output stream")
                vm.notify("Backup saved (.jdx.zip)")
            }.onFailure {
                vm.notify("Backup failed: ${it.message?.take(100)}")
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Could not read backup file")
                val bundle = ProjectBackup.restoreFromBytes(bytes)
                val newId = vm.projectStore.save(bundle.project)
                bundle.macros.forEach { (name, lines) -> vm.macroStore.put(name, lines) }
                vm.refreshProjects()
                vm.execute("project.load id=$newId")
                vm.notify("Restored '${bundle.project.name}' (${bundle.project.clips.size} clips)")
                onOpenStudio()
            }.onFailure {
                vm.notify("Restore failed: ${it.message?.take(100)}")
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(XSurface2, XBg, XBg))
            )
            .padding(16.dp)
    ) {
        // Brand Header
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(XPurple.copy(alpha = 0.25f))
                    .border(1.dp, XLineStrong, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("JA", color = XLavender, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Jadoon Studio X", color = XText, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${CommandRegistry.specs.size} commands · ${Agents.roles.size} agents · Offline Pro",
                    color = XMuted, fontSize = 11.sp
                )
            }
            IconAction(Icons.Default.Terminal, "Commands", tint = XLavender, onClick = onPalette)
            IconAction(Icons.Default.Settings, "Settings", tint = XText, onClick = onSettings)
        }

        Spacer(Modifier.height(16.dp))

        // Primary Create Card
        GlassCard(
            modifier = Modifier.clickable { vm.execute("project.new ratio=9:16"); onOpenStudio() }
        ) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                        .background(XPurple.copy(alpha = 0.26f))
                        .border(1.dp, XLineStrong, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = XLavender)
                }
                Spacer(Modifier.height(10.dp))
                Text("Create New Project", color = XText, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                Text("Zero login · Hardware Media3 · 101 LUTs · 100 SFX", color = XMuted, fontSize = 11.sp)
            }
        }

        Spacer(Modifier.height(12.dp))

        // 1-Tap Quick Ratio Presets + Import
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PillButton("Import Media", accent = true) {
                importLauncher.launch(arrayOf("video/*", "audio/*", "image/*"))
            }
            XChip("Backup .zip", false) {
                val safeName = vm.editorState.value.project.name.ifBlank { "project" }.replace(Regex("[^A-Za-z0-9_-]"), "_")
                backupLauncher.launch("${safeName}.jdx.zip")
            }
            XChip("Restore .zip", false) {
                restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
            }
            Catalogs.RATIOS.forEach { r ->
                XChip(r.label, false) {
                    vm.execute("project.new name=\"${r.label}\" ratio=${r.id}")
                    onOpenStudio()
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("Recent Projects (${projects.size})")

        if (projects.isEmpty()) {
            GlassCard {
                EmptyHint("No projects saved yet. Tap Create New Project or Import Media to start editing offline — no account required.")
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                items(projects, key = { it.id }) { entry ->
                    GlassCard(
                        modifier = Modifier.clickable {
                            vm.execute("project.load id=${entry.id}")
                            onOpenStudio()
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Movie, contentDescription = null, tint = XLavender)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, color = XText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "${entry.clips} clips · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.updatedAt))}",
                                    color = XMuted, fontSize = 11.sp
                                )
                            }
                            IconAction(Icons.Default.Delete, "Delete project", tint = XMuted) { deleteTarget = entry.id }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = XSurface2,
            title = { Text("Delete project?", color = XText) },
            text = { Text("This removes the saved file from your device.", color = XMuted) },
            confirmButton = {
                Button(
                    onClick = { vm.execute("project.delete id=$id"); deleteTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = XRed, contentColor = XBg)
                ) { Text("Delete") }
            },
            dismissButton = {
                OutlinedButton(onClick = { deleteTarget = null }) { Text("Keep", color = XText) }
            }
        )
    }
}

