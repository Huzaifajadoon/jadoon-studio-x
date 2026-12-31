package com.jadoonstudio.x.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JadoonAiSafetyTest {

    @Test
    fun secretRedactorMasksKeysAndBearerTokens() {
        val sample = "Using sk-1234567890abcdef and Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"
        val redacted = SecretRedactor.redact(sample)
        assertFalse(redacted.contains("1234567890"))
        assertFalse(redacted.contains("eyJhbGciOiJI"))
        assertTrue(redacted.contains("••••••••"))
    }

    @Test
    fun readOnlyModeBlocksMutationsButAllowsInspection() {
        assertEquals(GateDecision.ALLOW, AgentPermissions.evaluate("info", AgentAccessMode.READ_ONLY))
        assertEquals(GateDecision.DENY, AgentPermissions.evaluate("lut moody", AgentAccessMode.READ_ONLY))
        assertEquals(GateDecision.DENY, AgentPermissions.evaluate("delete.clip c1", AgentAccessMode.READ_ONLY))
    }

    @Test
    fun autoAllowStillAsksOnDestructiveWhenConfigured() {
        assertEquals(
            GateDecision.ALLOW,
            AgentPermissions.evaluate("lut moody", AgentAccessMode.AUTO_ALLOW, alwaysAskDestructive = true)
        )
        assertEquals(
            GateDecision.ASK,
            AgentPermissions.evaluate("export 1080p", AgentAccessMode.AUTO_ALLOW, alwaysAskDestructive = true)
        )
        assertEquals(
            GateDecision.DENY,
            AgentPermissions.evaluate("lut moody", AgentAccessMode.AUTO_ALLOW, deniedVerbs = setOf("lut"))
        )
    }
}

