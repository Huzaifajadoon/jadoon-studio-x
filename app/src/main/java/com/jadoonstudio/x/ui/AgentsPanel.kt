package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.agents.Agents

/**
 * The 14-agent crew. Every button dispatches an agent.* command; plans list
 * their commands VERBATIM and only apply after explicit approval — the
 * mandatory PLAN → PREVIEW → APPROVE → APPLY flow.
 */
@Composable
fun AgentsPanel(vm: StudioViewModel, onDismiss: () -> Unit) {
    val plans by vm.plans.collectAsState()
    var intent by remember { mutableStateOf("") }
    val safeIntent = intent.replace("\"", "'")

    Column(Modifier.fillMaxSize().background(XBg).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AI Crew", color = XText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    "${Agents.roles.size} agents · free local brains · optional provider key in Settings",
                    color = XMuted, fontSize = 12.sp
                )
            }
            IconAction(Icons.Default.Close, "Close agents", onClick = onDismiss)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = intent,
            onValueChange = { intent = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Intent: e.g. punchy travel reel, moody teal look, vertical…", color = XMuted, fontSize = 13.sp) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = XCyan, unfocusedBorderColor = XLine)
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { vm.execute("agent.auto $safeIntent") },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = XOrange, contentColor = XBg),
            shape = RoundedCornerShape(12.dp)
        ) { Text("🎬 Director auto-edit (multi-agent plan)", fontWeight = FontWeight.SemiBold) }
        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (plans.isNotEmpty()) {
                item { SectionTitle("Pending plans — review, then approve") }
                items(plans, key = { it.id }) { plan ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(XSurface)
                            .padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(plan.title, color = XText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(plan.source, color = XOrange, fontSize = 11.sp)
                        }
                        Text(plan.summary, color = XMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                        Column(
                            Modifier.fillMaxWidth().padding(top = 8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(XSurface2)
                                .padding(8.dp)
                        ) {
                            if (plan.commands.isEmpty()) {
                                Text("(no changes needed)", color = XMuted, fontSize = 12.sp)
                            }
                            plan.commands.forEach { line ->
                                Text(line, color = XCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.execute("agent.approve id=${plan.id}") },
                                colors = ButtonDefaults.buttonColors(containerColor = XCyan, contentColor = XBg),
                                enabled = plan.commands.isNotEmpty()
                            ) { Text("Approve (${plan.commands.size})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                            OutlinedButton(onClick = { vm.execute("agent.reject id=${plan.id}") }) {
                                Text("Reject", color = XRed, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            item { SectionTitle("Ask one agent") }
            items(Agents.roles, key = { it.id }) { role ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(XSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(role.emoji, fontSize = 20.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(role.label, color = XText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(role.tagline, color = XMuted, fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { vm.execute("agent.run role=${role.id} intent=\"$safeIntent\"") }) {
                        Text("Ask", color = XCyan, fontSize = 13.sp)
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
