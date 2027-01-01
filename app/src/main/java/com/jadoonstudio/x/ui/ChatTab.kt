package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.StudioViewModel
import com.jadoonstudio.x.agents.BillingGroup
import com.jadoonstudio.x.agents.Providers
import com.jadoonstudio.x.agents.SecretRedactor
import com.jadoonstudio.x.chat.ChatBlockStatus
import com.jadoonstudio.x.chat.ChatMessage

/**
 * Phone-first multi-turn Chat tab (completely separate from Crew/Agents).
 * Plain-text answers render as normal bubbles; proposed edits show a 1-tap
 * approval card executed through StudioViewModel.executeBatch() as one undo step.
 */
@Composable
fun ChatTab(vm: StudioViewModel) {
    val messages by vm.chatMessages.collectAsState()
    val busy by vm.chatBusy.collectAsState()
    val draft by vm.chatDraft.collectAsState()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val preset = Providers.preset(vm.settings.providerId)
    val hasRemote = vm.settings.providerId != "local" &&
        preset.billingGroup != BillingGroup.VIDEO_AI &&
        (vm.settings.apiKey().isNotBlank() || !preset.needsKey) &&
        vm.settings.baseUrl.ifBlank { preset.baseUrl }.isNotBlank()
    val activeLabel = if (hasRemote) {
        val modelName = vm.settings.model.ifBlank { preset.model }
        if (modelName.isNotBlank()) "${preset.label} · $modelName" else preset.label
    } else {
        "Offline fallback (add a provider key in Settings)"
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(XSurface2)
                    .border(1.dp, XLine, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    activeLabel,
                    color = if (hasRemote) XGreen else XMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            if (messages.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                IconAction(Icons.Default.DeleteSweep, "Clear chat", tint = XMuted) {
                    vm.clearChat()
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    EmptyHint(
                        "Ask anything about your edit or request changes in plain English.\n\n" +
                            "Examples:\n" +
                            "• \"How do I make this intro punchier?\"\n" +
                            "• \"Switch to 9:16 and add a cinema LUT\"\n" +
                            "• \"Split the clip at the playhead\""
                    )
                }
            }
            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    msg = msg,
                    onApprove = { vm.approveChatMessage(msg.id) },
                    onDiscard = { vm.discardChatMessage(msg.id) },
                    onUndo = { vm.execute("undo") },
                    onCopy = {
                        val copyText = SecretRedactor.redact(msg.proposedCommands.joinToString("\n"))
                        clipboard.setText(AnnotatedString(copyText))
                        vm.notify("Copied ${msg.proposedCommands.size} command(s)")
                    }
                )
            }
            if (busy) {
                item {
                    Text("Thinking…", color = XLavender, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            item { Spacer(Modifier.height(6.dp)) }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { vm.setChatDraft(it) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask or describe an edit…", color = XMuted, fontSize = 13.sp) },
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = XLavender,
                    unfocusedBorderColor = XLine
                )
            )
            IconAction(
                Icons.AutoMirrored.Filled.Send,
                "Send",
                tint = if (draft.isNotBlank() && !busy) XLavender else XMuted
            ) {
                if (draft.isNotBlank() && !busy) vm.sendChat(draft)
            }
        }
    }
}

@Composable
private fun ChatBubble(
    msg: ChatMessage,
    onApprove: () -> Unit,
    onDiscard: () -> Unit,
    onUndo: () -> Unit,
    onCopy: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
    ) {
        Column(
            Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (msg.isUser) XPurple.copy(alpha = 0.28f) else XSurface2)
                .border(1.dp, if (msg.isUser) XLineStrong else XLine, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!msg.isUser && msg.source.isNotBlank()) {
                Text(msg.source, color = XOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(SecretRedactor.redact(msg.text), color = XText, fontSize = 13.sp, lineHeight = 18.sp)

            if (msg.proposedCommands.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(XBg.copy(alpha = 0.85f))
                        .border(
                            1.dp,
                            when (msg.status) {
                                ChatBlockStatus.PENDING_APPROVAL -> XOrange.copy(alpha = 0.55f)
                                ChatBlockStatus.APPLIED -> XGreen.copy(alpha = 0.45f)
                                else -> XLine
                            },
                            RoundedCornerShape(10.dp)
                        )
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (msg.diffSummary.isNotBlank()) {
                        Text(msg.diffSummary, color = XOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    msg.proposedCommands.forEach { cmd ->
                        Text(
                            SecretRedactor.redact(cmd),
                            color = XLavender,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (msg.status) {
                        ChatBlockStatus.PENDING_APPROVAL -> {
                            Button(
                                onClick = onApprove,
                                colors = ButtonDefaults.buttonColors(containerColor = XGreen, contentColor = XBg),
                                modifier = Modifier.weight(1f)
                            ) { Text("Approve", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                            OutlinedButton(onClick = onDiscard) {
                                Text("Discard", color = XRed, fontSize = 12.sp)
                            }
                        }
                        ChatBlockStatus.APPLIED -> {
                            Text("Applied", color = XGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(
                                "Undo",
                                color = XLavender,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(onClick = onUndo).padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                        ChatBlockStatus.DISCARDED -> {
                            Text("Discarded", color = XMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        }
                        else -> Spacer(Modifier.weight(1f))
                    }
                    Text(
                        "Copy",
                        color = XMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable(onClick = onCopy).padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
