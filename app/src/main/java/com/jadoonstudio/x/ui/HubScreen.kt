package com.jadoonstudio.x.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VideoFile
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import java.text.DateFormat
import java.util.Date

/** Zero-login home: recent projects, new project, import media. */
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

    Column(Modifier.fillMaxSize().background(XBg).padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Jadoon Studio X", color = XText, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Native editor · ${com.jadoonstudio.x.core.CommandRegistry.specs.size} commands · ${com.jadoonstudio.x.agents.Agents.roles.size} agents · no login",
                    color = XMuted, fontSize = 13.sp
                )
            }
            IconAction(Icons.Default.Terminal, "Command palette", onClick = onPalette)
            IconAction(Icons.Default.Settings, "Settings", onClick = onSettings)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { vm.execute("project.new"); onOpenStudio() },
                colors = ButtonDefaults.buttonColors(containerColor = XCyan, contentColor = XBg),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("New project", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("video/*", "audio/*", "image/*")) },
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.VideoFile, contentDescription = null, tint = XOrange)
                Spacer(Modifier.width(6.dp))
                Text("Import media", color = XText)
            }
        }
        Spacer(Modifier.height(24.dp))
        SectionTitle("Recent projects")
        if (projects.isEmpty()) {
            EmptyHint("Nothing saved yet. Start a new project or import media — everything works offline, no account needed. Your edits save with project.save or the save button in the studio.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(projects, key = { it.id }) { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(XSurface)
                            .clickable {
                                vm.execute("project.load id=${entry.id}")
                                onOpenStudio()
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Movie, contentDescription = null, tint = XCyan)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.name, color = XText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                "${entry.clips} clips · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(entry.updatedAt))}",
                                color = XMuted, fontSize = 12.sp
                            )
                        }
                        IconAction(Icons.Default.Delete, "Delete project", tint = XMuted) { deleteTarget = entry.id }
                    }
                }
            }
        }
    }

    deleteTarget?.let { id ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = XSurface2,
            title = { Text("Delete project?", color = XText) },
            text = { Text("This removes the saved file. Open projects are not affected.", color = XMuted) },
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
