package com.jadoonstudio.x.core

import com.jadoonstudio.x.agents.BillingGroup
import com.jadoonstudio.x.agents.CrewSettings
import com.jadoonstudio.x.agents.Providers
import com.jadoonstudio.x.agents.localBrain2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HardeningFixesTest {

    private fun populated(): Pair<Engine, FakeHost> {
        val (e, h) = freshEngine()
        e.adoptProject(populatedProject())
        return e to h
    }

    @Test fun typoCorrectorRepairsArgsWithoutRegexCrash() {
        assertEquals("clip.transform scale=1.2", TypoCorrector.repair("clip.trnsform scale=1.2"))
        assertEquals("clip.color brightness=1.2", TypoCorrector.repair("clpi.color birghtness=1.2"))
    }

    @Test fun splitPreservesAndShiftsKeyframes() {
        val (e, _) = populated()
        e.execute("kf.add id=vid1 at=0 opacity=0 scale=1.0")
        e.execute("kf.add id=vid1 at=4000 opacity=1 scale=2.0")
        assertTrue(e.execute("clip.split id=vid1 at=2000").ok)

        val left = e.state.project.clip("vid1")!!
        val right = e.state.project.clips.first { it.id != "vid1" && it.name == "A" }
        assertTrue(left.kfs.size >= 2)
        assertEquals(2.0f, left.kfs.last().timeSec, 0.01f)
        assertEquals(0.5f, left.kfs.last().opacity, 0.05f)
        assertEquals(1.5f, left.kfs.last().scale, 0.05f)

        assertTrue(right.kfs.size >= 2)
        assertEquals(0.0f, right.kfs.first().timeSec, 0.01f)
        assertEquals(0.5f, right.kfs.first().opacity, 0.05f)
        assertEquals(1.5f, right.kfs.first().scale, 0.05f)
        assertEquals(2.0f, right.kfs.last().timeSec, 0.01f)
        assertEquals(1.0f, right.kfs.last().opacity, 0.01f)
    }

    @Test fun splitAllAndTrimLeftPreserveKeyframes() {
        val (e, _) = populated()
        e.execute("kf.add id=vid1 at=0 opacity=0")
        e.execute("kf.add id=vid1 at=4000 opacity=1")
        assertTrue(e.execute("clip.split_all at=2000").ok)
        val right = e.state.project.clips.first { it.id != "vid1" && it.name == "A" }
        assertTrue(right.kfs.isNotEmpty())
        assertEquals(0.0f, right.kfs.first().timeSec, 0.01f)

        val (e2, _) = populated()
        e2.execute("kf.add id=vid1 at=0 opacity=0")
        e2.execute("kf.add id=vid1 at=4000 opacity=1")
        assertTrue(e2.execute("clip.trim_left id=vid1 at=2000").ok)
        val trimmed = e2.state.project.clip("vid1")!!
        assertEquals(2000L, trimmed.startMs)
        assertEquals(4000L, trimmed.durationMs)
        assertEquals(0.0f, trimmed.kfs.first().timeSec, 0.01f)
        assertEquals(2.0f, trimmed.kfs.last().timeSec, 0.01f)
    }

    @Test fun setPlayheadClampsUpperBound() {
        val (e, _) = populated()
        val maxDur = e.state.project.durationMs
        e.setPlayhead(maxDur + 99_999L)
        assertEquals(maxDur, e.state.playheadMs)
        e.setPlayhead(-500L)
        assertEquals(0L, e.state.playheadMs)
    }

    @Test fun lockedTrackBlocksMutations() {
        val (e, _) = populated()
        assertTrue(e.execute("track.lock id=V1 on=true").ok)
        assertFalse(e.execute("clip.delete id=vid1").ok)
        assertNotNull(e.state.project.clip("vid1"))
        assertFalse(e.execute("clip.move id=vid1 start=1200").ok)
        assertEquals(0L, e.state.project.clip("vid1")!!.startMs)
        assertFalse(e.execute("clip.trim id=vid1 start=500 end=2000").ok)
        assertFalse(e.execute("clip.split id=vid1 at=2000").ok)
    }

    @Test fun audioIsolateAndPresetBakeSingleEqSourceOfTruth() {
        val (e, _) = populated()
        assertTrue(e.execute("audio.isolate id=aud1 mode=voice").ok)
        val isolated = e.state.project.clip("aud1")!!
        assertEquals(-4f, isolated.eqLow, 0.01f)
        assertEquals(4f, isolated.eqMid, 0.01f)
        assertEquals(2f, isolated.eqHigh, 0.01f)

        val preset = Catalogs.findAudioPreset("studio-voice-1")!!
        assertTrue(e.execute("audio.preset id=aud1 preset=studio-voice-1").ok)
        val afterPreset = e.state.project.clip("aud1")!!
        assertEquals(preset.lowDb, afterPreset.eqLow, 0.01f)
        assertEquals(preset.midDb, afterPreset.eqMid, 0.01f)
        assertEquals(preset.highDb, afterPreset.eqHigh, 0.01f)
    }

    @Test fun layerMoveRejectsCrossTypeTrackMove() {
        val (e, _) = populated()
        // populatedProject tracks: V1 (visual), L1 (visual), S1 (audio)
        assertFalse(e.execute("clip.layer_up id=aud1").ok)
        assertEquals("S1", e.state.project.clip("aud1")!!.trackId)
        assertFalse(e.execute("clip.layer_down id=txt1").ok)
        assertEquals("L1", e.state.project.clip("txt1")!!.trackId)
    }

    @Test fun commandRegistryParityAndSfxBrain() {
        val registryIds = CommandRegistry.specs.map { it.id }.toSet()
        val missing = Engine.EDITABLE.filterNot { it in registryIds }
        assertTrue("EDITABLE verbs missing from CommandRegistry: $missing", missing.isEmpty())

        val sfxCmds = localBrain2("sfx", "add whoosh", populatedProject(), null)
        assertNotNull(sfxCmds)
        assertTrue(sfxCmds!!.isNotEmpty())
        assertTrue(sfxCmds.all { it.startsWith("sfx.add preset=whoosh-tight") })
    }

    @Test fun macroStripsHardcodedUuid() {
        val (e, h) = populated()
        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        val clip = e.state.project.clips.first().copy(id = uuid)
        e.adoptProject(e.state.project.copy(clips = e.state.project.clips + clip))
        e.execute("macro.record name=\"Portable\"")
        e.execute("clip.volume id=$uuid v=0.8")
        e.execute("macro.stop")
        val saved = h.macros().all()["Portable"]!!
        assertEquals(1, saved.size)
        assertFalse(saved[0].contains(uuid))
    }

    @Test fun specialistProvidersExcludedFromChatRouting() {
        val specialistIds = listOf("runway", "kling", "elevenlabs", "deepgram", "assemblyai", "shotstack", "twelvelabs")
        for (id in specialistIds) {
            val preset = Providers.preset(id)
            assertEquals(BillingGroup.VIDEO_AI, preset.billingGroup)
            val cs = CrewSettings(providerId = id, apiKey = "sk-test")
            assertTrue(cs.isSpecialist)
            assertFalse(cs.hasRemote)
        }
    }

    @Test fun clipMoveRejectsCrossTypeTrackAndLockedDest() {
        val (e, _) = populated()
        assertFalse(e.execute("clip.move id=aud1 start=500 track=V1").ok)
        assertFalse(e.execute("clip.move id=vid1 start=500 track=S1").ok)
        assertTrue(e.execute("track.lock id=L1 on=true").ok)
        assertFalse(e.execute("clip.move id=vid1 start=500 track=L1").ok)
    }
    @Test fun lockedTrackBlocksDuplicateExtractUngroupAndCreation() {
        val (e, _) = populated()
        assertTrue(e.execute("clip.group id=vid1 tag=grpA").ok)
        assertTrue(e.execute("track.lock id=V1 on=true").ok)
        assertFalse(e.execute("clip.duplicate id=vid1").ok)
        assertFalse(e.execute("clip.extract_audio id=vid1").ok)
        assertFalse(e.execute("clip.ungroup id=vid1").ok)
        assertFalse(e.execute("track.delete id=V1").ok)
        assertTrue(e.execute("track.lock id=S1 on=true").ok)
        assertFalse(e.execute("sfx.add preset=whoosh-tight").ok)
    }
    @Test fun groupMoveMovesAllGroupedClipsTogether() {
        val (e, _) = populated()
        assertTrue(e.execute("clip.group id=vid1 tag=sync1").ok)
        assertTrue(e.execute("clip.group id=aud1 tag=sync1").ok)
        val vb = e.state.project.clip("vid1")!!.startMs; val ab = e.state.project.clip("aud1")!!.startMs
        assertTrue(e.execute("clip.move id=vid1 start=${vb + 1000L}").ok)
        assertEquals(vb + 1000L, e.state.project.clip("vid1")!!.startMs)
        assertEquals(ab + 1000L, e.state.project.clip("aud1")!!.startMs)
    }
    @Test fun rippleSkipsLockedTracksAndPreservesGroupedAudio() {
        val (e, _) = populated()
        assertTrue(e.execute("clip.move id=vid1 start=1000").ok)
        assertTrue(e.execute("track.lock id=V1 on=true").ok)
        assertFalse(e.execute("timeline.ripple").ok)
        assertTrue(e.execute("track.lock id=V1 on=false").ok)
        assertTrue(e.execute("clip.group id=vid1 tag=rip1").ok)
        assertTrue(e.execute("clip.group id=aud1 tag=rip1").ok)
        val ab = e.state.project.clip("aud1")!!.startMs
        assertTrue(e.execute("timeline.ripple").ok)
        assertEquals(0L, e.state.project.clip("vid1")!!.startMs)
        assertEquals((ab - 1000L).coerceAtLeast(0L), e.state.project.clip("aud1")!!.startMs)
    }
}
