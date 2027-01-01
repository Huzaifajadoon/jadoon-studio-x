package com.jadoonstudio.x.chat

import com.jadoonstudio.x.agents.AgentAccessMode
import com.jadoonstudio.x.core.EditorState
import com.jadoonstudio.x.core.Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAssistantTest {

    @Test
    fun plainTextReplyProducesNoCommands() {
        val reply = "To make your reel punchier, keep cuts under 2 seconds and add captions."
        assertTrue(ChatAssistant.extractCommands(reply).isEmpty())
        assertEquals(reply, ChatAssistant.stripCommandBlock(reply))
    }

    @Test
    fun extractsValidCommandsAndBlocksAgentVerbs() {
        val reply = """
            I'll set vertical ratio and add a subtle zoom.
            ```commands
            project.ratio ratio=9:16
            agent.run role=colorist intent=moody
            clip.color lut=cinema-pro
            ```
        """.trimIndent()
        val cmds = ChatAssistant.extractCommands(reply)
        assertEquals(listOf("project.ratio ratio=9:16", "clip.color lut=cinema-pro"), cmds)
        assertFalse(ChatAssistant.stripCommandBlock(reply).contains("project.ratio"))
    }

    @Test
    fun editorContextIncludesPlayheadFpsAndExcludesAgentCommands() {
        val state = EditorState(project = Project(name = "Test", fps = 60), playheadMs = 4200L)
        val ctx = ChatAssistant.buildEditorContext(state)
        assertTrue(ctx.contains("PLAYHEAD_MS: 4200"))
        assertTrue(ctx.contains("fps=60"))
        assertFalse(ctx.contains("agent.run"))
    }

    @Test
    fun permissionGateBlocksReadOnlyAndFlagsDestructive() {
        val cmds = listOf("clip.color lut=cinema-pro", "clip.delete")
        val (roAllowed, roSummary) = ChatAssistant.gateCommands(cmds, AgentAccessMode.READ_ONLY)
        assertTrue(roAllowed.isEmpty())
        assertTrue(roSummary.contains("blocked"))

        val (askAllowed, askSummary) = ChatAssistant.gateCommands(cmds, AgentAccessMode.ASK_BEFORE_APPLY)
        assertEquals(2, askAllowed.size)
        assertTrue(askSummary.contains("1 destructive"))
    }
}
