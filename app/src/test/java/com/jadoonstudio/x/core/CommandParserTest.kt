package com.jadoonstudio.x.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {

    @Test fun parseMsPlainMilliseconds() = assertEquals(2500L, parseMs("2500"))

    @Test fun parseMsSecondsSuffix() = assertEquals(2500L, parseMs("2.5s"))

    @Test fun parseMsMinuteColon() = assertEquals(62000L, parseMs("1:02"))

    @Test fun parseMsFractionalColon() = assertEquals(62500L, parseMs("1:02.5"))

    @Test fun parseMsHourColon() = assertEquals(62250L, parseMs("0:01:02.25"))

    @Test fun parseMsNegative() = assertEquals(-500L, parseMs("-500"))

    @Test fun parseMsInvalid() {
        assertNull(parseMs(""))
        assertNull(parseMs("abc"))
        assertNull(parseMs("1:xx"))
    }

    @Test fun parseQuotedArgs() {
        val p = CommandParser.parse("""clip.add kind=text text="Hello World" dur=3000""")!!
        assertEquals("clip.add", p.verb)
        assertEquals("Hello World", p.str("text"))
        assertEquals(3000L, p.l("dur", 0))
        assertEquals("text", p.str("kind"))
    }

    @Test fun parsePositionalRemainder() {
        val p = CommandParser.parse("agent.auto punchy travel reel")!!
        assertEquals("agent.auto", p.verb)
        assertEquals("punchy travel reel", p.positional)
    }

    @Test fun parseMixedPositionalAndNamed() {
        val p = CommandParser.parse("""agent.run colorist make it moody role=colorist""")!!
        assertEquals("colorist", p.str("role"))
        assertEquals("colorist make it moody", p.positional)
    }

    @Test fun parseSkipsCommentsAndBlanks() {
        assertNull(CommandParser.parse(""))
        assertNull(CommandParser.parse("   "))
        assertNull(CommandParser.parse("# a comment"))
    }

    @Test fun parseLowercasesVerbAndKeys() {
        val p = CommandParser.parse("CLIP.SPEED V=2")!!
        assertEquals("clip.speed", p.verb)
        assertEquals(2f, p.f("v", 0f), 0f)
    }

    @Test fun booleanForms() {
        for (t in listOf("true", "1", "on", "yes", "TRUE", "On")) {
            assertTrue(CommandParser.parse("clip.mute on=$t")!!.b("on", false))
        }
        for (f in listOf("false", "0", "off", "no", "OFF")) {
            assertFalse(CommandParser.parse("clip.mute on=$f")!!.b("on", true))
        }
        assertTrue(CommandParser.parse("clip.mute")!!.b("on", true))
    }

    @Test fun registryHasAllUniqueCommands() {
        assertTrue("Expected >= 90 commands", CommandRegistry.specs.size >= 90)
        assertEquals(CommandRegistry.specs.size, CommandRegistry.specs.map { it.id }.distinct().size)
    }

    @Test fun everyExampleParsesToItsOwnVerb() {
        CommandRegistry.specs.forEach { spec ->
            val parsed = CommandParser.parse(spec.example)
            assertTrue("example missing for ${spec.id}", parsed != null)
            assertEquals("example verb mismatch for ${spec.id}", spec.id, parsed!!.verb)
        }
    }

    @Test fun editableVerbsAreAllRegistered() {
        Engine.EDITABLE.forEach { verb ->
            assertTrue("EDITABLE verb '$verb' not in registry", CommandRegistry.isValid(verb))
        }
    }

    @Test fun searchFindsBySubstring() {
        assertTrue(CommandRegistry.search("split").any { it.id == "clip.split" })
        assertTrue(CommandRegistry.search("captions").all { it.category == "Captions" || it.id.contains("captions") || it.summary.contains("caption", true) })
        assertEquals(CommandRegistry.specs.size, CommandRegistry.search("").size)
    }

    @Test fun newVerbsAreRegistered() {
        assertTrue(CommandRegistry.isValid("captions.shift"))
        assertTrue(CommandRegistry.isValid("playhead.next"))
        assertTrue(CommandRegistry.isValid("playhead.prev"))
        assertTrue(CommandRegistry.isValid("audio.eq"))
        assertTrue(CommandRegistry.isValid("audio.duck"))
        assertTrue(CommandRegistry.isValid("sfx.add"))
        assertTrue(CommandRegistry.isValid("clip.chroma"))
        assertTrue(CommandRegistry.isValid("clip.mask"))
        assertTrue(CommandRegistry.isValid("timeline.beats"))
    }
}

