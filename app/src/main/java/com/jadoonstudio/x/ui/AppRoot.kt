package com.jadoonstudio.x.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel

/**
 * Top-level navigation: hub ⇄ studio ⇄ settings, with palette / agents /
 * export overlays. All notifications surface in one snackbar. Substantial
 * natural-language edits show an approval dialog BEFORE anything changes.
 * Global shortcuts: Ctrl+K palette, Ctrl+Z undo, Ctrl+Shift+Z / Ctrl+Y redo,
 * Ctrl+S save.
 */
@Composable
fun AppRoot(vm: StudioViewModel) {
    var screen by remember { mutableStateOf("hub") }
    var showPalette by remember { mutableStateOf(false) }
    var showAgents by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val plans by vm.plans.collectAsState()
    val nlPlan by vm.nlPlan.collectAsState()

    LaunchedEffect(Unit) {
        vm.notifications.collect { msg ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(msg)
        }
    }

        // Keep legacy plans state observed without auto-popping the hidden Crew UI.
    LaunchedEffect(plans) { }

    BackHandler(enabled = showPalette || showAgents || showExport || screen != "hub") {
        when {
            showPalette -> showPalette = false
            showExport -> showExport = false
            showAgents -> showAgents = false
            else -> screen = "hub"
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(XBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || !e.isCtrlPressed) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.K -> { showPalette = !showPalette; true }
                    Key.Z -> { vm.execute(if (e.isShiftPressed) "redo" else "undo"); true }
                    Key.Y -> { vm.execute("redo"); true }
                    Key.S -> { vm.execute("project.save"); true }
                    else -> false
                }
            }
    ) {
        when (screen) {
            "studio" -> StudioScreen(
                vm,
                onBack = { screen = "hub" },
                onPalette = { showPalette = true },
                onAgents = { showAgents = true },
                onExport = { showExport = true }
            )
            "settings" -> SettingsScreen(vm, onBack = { screen = "hub" })
            else -> HubScreen(
                vm,
                onOpenStudio = { screen = "studio" },
                onSettings = { screen = "settings" },
                onPalette = { showPalette = true }
            )
        }

        if (showAgents) {
            Box(Modifier.fillMaxSize().background(XBg.copy(alpha = 0.98f))) {
                AgentsPanel(vm, onDismiss = { showAgents = false })
            }
        }
        if (showExport) ExportDialog(vm, onDismiss = { showExport = false })
        if (showPalette) CommandPalette(vm, onDismiss = { showPalette = false })

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    nlPlan?.let { cmds ->
        AlertDialog(
            onDismissRequest = { vm.rejectNl() },
            containerColor = XSurface2,
            title = { Text("Apply this edit?", color = XText, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "${cmds.size} commands — one undo step. Nothing changes until you approve.",
                        color = XMuted, fontSize = 13.sp
                    )
                    Column(
                        Modifier.padding(top = 10.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                    ) {
                        cmds.forEach { line ->
                            Text(
                                line,
                                color = XCyan, fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { vm.approveNl() },
                    colors = ButtonDefaults.buttonColors(containerColor = XCyan, contentColor = XBg)
                ) { Text("Approve", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { vm.rejectNl() }) { Text("Reject", color = XText) }
            }
        )
    }
}
