package com.jadoonstudio.x.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jadoonstudio.x.agents.SecretRedactor

enum class CommandBlockStatus {
    APPLIED,
    PENDING_APPROVAL,
    FAILED,
    UNDONE
}

/**
 * Warp-inspired atomic Command/Output Block.
 * Every command is isolated so Copy, Re-Run, Approve, and Undo act on THIS block only
 * (avoiding Cursor v2.0.34-style cross-agent undo wipes).
 */
data class CommandBlock(
    val id: String,
    val command: String,
    val output: String,
    val status: CommandBlockStatus = CommandBlockStatus.APPLIED,
    val sourceLabel: String = "Jadoon AI",
    val diffSummary: String = ""
)

@Composable
fun CommandBlocksView(
    blocks: List<CommandBlock>,
    onApprove: (CommandBlock) -> Unit,
    onUndo: (CommandBlock) -> Unit,
    onRerun: (CommandBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "COMMAND BLOCKS (${blocks.size})",
                color = XMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            if (blocks.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(XSurface2)
                        .border(1.dp, XLineStrong, RoundedCornerShape(999.dp))
                        .clickable {
                            val batch = blocks.joinToString("\n") { SecretRedactor.redact(it.command) }
                            clipboard.setText(AnnotatedString(batch))
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text("Copy All Batch", color = XLavender, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (blocks.isEmpty()) {
            EmptyHint("Run any exact command or prompt above — every step appears here as a copyable, undoable block.")
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(blocks, key = { it.id }) { block ->
                CommandBlockCard(
                    block = block,
                    onCopy = {
                        clipboard.setText(AnnotatedString(SecretRedactor.redact(block.command)))
                    },
                    onApprove = { onApprove(block) },
                    onUndo = { onUndo(block) },
                    onRerun = { onRerun(block) }
                )
            }
        }
    }
}

@Composable
private fun CommandBlockCard(
    block: CommandBlock,
    onCopy: () -> Unit,
    onApprove: () -> Unit,
    onUndo: () -> Unit,
    onRerun: () -> Unit
) {
    val badgeColor = when (block.status) {
        CommandBlockStatus.APPLIED -> XGreen
        CommandBlockStatus.PENDING_APPROVAL -> XOrange
        CommandBlockStatus.FAILED -> XRed
        CommandBlockStatus.UNDONE -> XMuted
    }
    val badgeText = when (block.status) {
        CommandBlockStatus.APPLIED -> "Applied"
        CommandBlockStatus.PENDING_APPROVAL -> "Needs Approval"
        CommandBlockStatus.FAILED -> "Failed"
        CommandBlockStatus.UNDONE -> "Undone"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(XGlass)
            .border(1.dp, if (block.status == CommandBlockStatus.PENDING_APPROVAL) XOrange.copy(alpha = 0.6f) else XLine, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(badgeColor))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = SecretRedactor.redact(block.command),
                    color = XText,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(badgeColor.copy(alpha = 0.16f))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(badgeText, color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (block.status == CommandBlockStatus.PENDING_APPROVAL && block.diffSummary.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(XOrange.copy(alpha = 0.12f))
                    .border(1.dp, XOrange.copy(alpha = 0.35f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Timeline impact: ${block.diffSummary}",
                    color = XOrange,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (block.output.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(XBg.copy(alpha = 0.85f))
                    .padding(9.dp)
            ) {
                Text(
                    text = SecretRedactor.redact(block.output),
                    color = XMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 16.sp
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(block.sourceLabel, color = XMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
            if (block.status == CommandBlockStatus.PENDING_APPROVAL) {
                BlockActionPill("Approve", XPurple, Color.White, onApprove)
            }
            if (block.status == CommandBlockStatus.APPLIED) {
                BlockActionPill("Undo", XSurface2, XText, onUndo)
            }
            BlockActionPill("Re-run", XSurface2, XLavender, onRerun)
            BlockActionPill("Copy", XSurface2, XText, onCopy)
        }
        Spacer(Modifier.height(1.dp))
    }
}

@Composable
private fun BlockActionPill(
    label: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, XLine, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

