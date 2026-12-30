package com.jadoonstudio.x.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Engine behavior, part 2: captions, tracks, media host routing, motion, help. */
class EngineExtraTest {

    private fun populated(): Pair<Engine, FakeHost> {
        val (e, h) = freshEngine()
        e.adoptProject(populatedProject())
        return e to h
    }

    @Test fun captionsImportCreatesClips() {
        val (e, _) = freshEngine()
        val srt = "1\n00:00:00,000 --> 00:00:02,000\nHello\n\n2\n00:00:02,500 --> 00:00:04,000\nWorld"
        assertTrue(e.execute("captions.import content=\"$srt\"").ok)
        val caps = e.state.project.clips.filter { it.name.startsWith("Caption") }
        assertEquals(2, caps.size)
        assertEquals(0L, caps[0].startMs)
        assertEquals(2000L, caps[0].durationMs)
        assertEquals("Hello", caps[0].text)
        assertEquals(2500L, caps[1].startMs)
    }

    @Test fun captionsScriptOnEmptyProjectSpans15s() {
        val (e, _) = freshEngine()
        assertTrue(e.execute("captions.script text=\"Hook\\nStory\\nCTA\"").ok)
        val caps = e.state.project.clips.filter { it.name.startsWith("Caption") }.sortedBy { it.startMs }
        assertEquals(3, caps.size)
        assertEquals(0L, caps[0].startMs)
        assertEquals(4920L, caps[0].endMs) // 5000 - min(80, 500)
        assertEquals(10000L, caps[2].startMs)
        assertEquals(14920L, caps[2].endMs)
    }

    @Test fun captionsStyleOnlyTouchesCaptions() {
        val (e, _) = populated()
        e.execute("captions.script text=\"One\\nTwo\"")
        assertTrue(e.execute("captions.style color=#FFD700 size=30 bold=true").ok)
        val caps = e.state.project.clips.filter { it.name.startsWith("Caption") }
        assertTrue(caps.all { it.textColorHex == "#FFD700" && it.fontSizeSp == 30f && it.bold })
        assertEquals("#FFFFFF", e.state.project.clip("txt1")!!.textColorHex) // Title untouched
    }

    @Test fun captionsShiftMovesAndClamps() {
        val (e, _) = freshEngine()
        e.execute("captions.script text=\"One\\nTwo\"")
        assertTrue(e.execute("captions.shift ms=250").ok)
        val caps = e.state.project.clips.filter { it.name.startsWith("Caption") }.sortedBy { it.startMs }
        assertEquals(250L, caps[0].startMs)
        e.execute("captions.shift ms=-99999")
        assertTrue(e.state.project.clips.filter { it.name.startsWith("Caption") }.all { it.startMs == 0L })
    }

    @Test fun captionsShiftErrorCases() {
        val (e, _) = freshEngine()
        assertFalse(e.execute("captions.shift ms=250").ok) // no captions
        e.execute("captions.script text=\"One\"")
        assertFalse(e.execute("captions.shift ms=0").ok) // zero delta
        assertFalse(e.execute("captions.shift").ok)
    }

    @Test fun trackLifecycle() {
        val (e, _) = populated()
        assertTrue(e.execute("track.add name=\"BGM\" audio=true").ok)
        val bgm = e.state.project.tracks.first { it.name == "BGM" }
        assertTrue(bgm.isAudio)
        assertTrue(e.execute("track.rename id=${bgm.id} name=\"Music 2\"").ok)
        assertTrue(e.execute("track.toggle id=L1").ok)
        assertFalse(e.state.project.track("L1")!!.visible)
        assertTrue(e.execute("track.lock id=V1 on=true").ok)
        assertTrue(e.state.project.track("V1")!!.locked)
        assertTrue(e.execute("track.delete id=L1").ok)
        assertNull(e.state.project.track("L1"))
        assertNull(e.state.project.clip("txt1")) // its clips went too
    }

    @Test fun cannotDeleteLastTrack() {
        val (e, _) = freshEngine()
        e.execute("track.delete id=L1")
        e.execute("track.delete id=S1")
        assertFalse(e.execute("track.delete id=V1").ok)
    }

    @Test fun importUsesHostProbe() {
        val (e, h) = freshEngine()
        h.durations["content://media/clip9"] = 7000L
        h.kinds["content://media/clip9"] = ClipKind.AUDIO
        assertTrue(e.execute("import.media uri=content://media/clip9").ok)
        val c = e.state.selected!!
        assertEquals(7000L, c.durationMs)
        assertEquals(ClipKind.AUDIO, c.kind)
        assertEquals("S1", c.trackId)
    }

    @Test fun saveLoadDeleteRoundTrip() {
        val (e, h) = populated()
        e.execute("project.rename name=\"Saved Version\"")
        assertTrue(e.execute("project.save").ok)
        assertTrue(h.saved.containsKey("proj-demo"))
        e.execute("project.rename name=\"Scratch\"")
        assertTrue(e.execute("project.load id=proj-demo").ok)
        assertEquals("Saved Version", e.state.project.name)
        assertTrue(e.execute("project.delete id=proj-demo").ok)
        assertFalse(e.execute("project.load id=proj-demo").ok)
        assertFalse(e.execute("project.delete id=proj-demo").ok)
    }

    @Test fun hostRoutingForTransportExportAgents() {
        val (e, h) = populated()
        e.execute("play"); assertTrue(h.playing)
        e.execute("pause"); assertFalse(h.playing)
        e.execute("toggle"); assertTrue(h.playing)
        e.execute("export.video height=720 fps=60")
        assertTrue(h.exports.contains("video:720:60"))
        e.execute("export.srt"); assertTrue(h.exports.contains("srt"))
        e.execute("export.frame ms=1234"); assertTrue(h.exports.contains("frame:1234"))
        e.execute("export.meta"); assertTrue(h.exports.contains("meta"))
        e.execute("agent.run colorist make it moody")
        assertEquals("colorist" to "make it moody", h.agentRuns.last())
        e.execute("agent.auto punchy reel")
        assertEquals("punchy reel", h.autoRuns.last())
        e.execute("agent.approve id=p1"); assertTrue(h.approvals.contains("p1"))
        e.execute("agent.reject id=p2"); assertTrue(h.rejections.contains("p2"))
    }

    @Test fun fadeInAddsOpacityKeyframes() {
        val (e, _) = populated()
        assertTrue(e.execute("clip.fade id=vid1 dir=in dur=800").ok)
        val kfs = e.state.project.clip("vid1")!!.kfs
        assertEquals(2, kfs.size)
        assertEquals(0f, kfs[0].timeSec, 0.001f)
        assertEquals(0f, kfs[0].opacity, 0.001f)
        assertEquals(0.8f, kfs[1].timeSec, 0.001f)
        assertEquals(1f, kfs[1].opacity, 0.001f)
    }

    @Test fun fadeOutEndsAtZeroOpacity() {
        val (e, _) = populated()
        e.execute("clip.fade id=vid1 dir=out dur=700")
        val kfs = e.state.project.clip("vid1")!!.kfs
        assertEquals(6f, kfs.last().timeSec, 0.001f)
        assertEquals(0f, kfs.last().opacity, 0.001f)
    }

    @Test fun keyframeAddTakesMilliseconds() {
        val (e, _) = populated()
        e.execute("kf.add id=vid1 at=0 scale=1")
        e.execute("kf.add id=vid1 at=2000 scale=1.5")
        val kfs = e.state.project.clip("vid1")!!.kfs
        assertEquals(2, kfs.size)
        assertEquals(0f, kfs[0].timeSec, 0.001f)
        assertEquals(2f, kfs[1].timeSec, 0.001f) // 2000ms -> 2s clip-local
        assertEquals(1.5f, kfs[1].scale, 0.001f)
        assertTrue(e.execute("kf.easing id=vid1 preset=overshoot").ok)
        assertEquals(easingCurve("overshoot"), e.state.project.clip("vid1")!!.kfCurve)
        assertTrue(e.execute("kf.clear id=vid1").ok)
        assertTrue(e.state.project.clip("vid1")!!.kfs.isEmpty())
    }

    @Test fun unknownEasingPresetRejected() {
        val (e, _) = populated()
        assertFalse(e.execute("kf.easing id=vid1 preset=wobble").ok)
    }

    @Test fun helpAndUnknownSuggestion() {
        val (e, _) = freshEngine()
        val help = e.execute("help cmd=clip.split")
        assertTrue(help.ok)
        assertTrue(help.message.contains("clip.split"))
        assertTrue(e.execute("help.list").message.contains("project.new"))
        val unknown = e.execute("clip.zzz")
        assertFalse(unknown.ok)
        assertTrue(unknown.message.contains("did you mean"))
        assertFalse(e.execute("help cmd=not.a.command").ok)
    }

    @Test fun everyRegistryExampleDispatchesWithoutUnknownVerb() {
        val (e, _) = populated()
        CommandRegistry.specs.forEach { spec ->
            val r = e.execute(spec.example)
            assertFalse("unknown verb for ${spec.id}: ${r.message}", r.message.contains("unknown command"))
        }
    }

    @Test fun clipAddTextDefaultsAndSelection() {
        val (e, _) = freshEngine()
        assertTrue(e.execute("clip.add kind=text text=\"Hi\"").ok)
        val c = e.state.selected!!
        assertEquals(ClipKind.TEXT, c.kind)
        assertEquals("L1", c.trackId)
        assertEquals(3000L, c.durationMs)
        assertEquals("Hi", c.text)
    }

    @Test fun duplicateLandsAfterOriginal() {
        val (e, _) = populated()
        assertTrue(e.execute("clip.duplicate id=vid1").ok)
        val copy = e.state.selected!!
        assertEquals(6000L, copy.startMs)
        assertEquals("A copy", copy.name)
        assertFalse(copy.id == "vid1")
    }

    @Test fun projectRatioAndMeta() {
        val (e, _) = freshEngine()
        e.execute("project.ratio ratio=9:16")
        assertEquals(9, e.state.project.ratioW)
        assertEquals(16, e.state.project.ratioH)
        e.execute("project.meta key=title value=\"My Video\"")
        assertEquals("My Video", e.state.project.meta["title"])
        assertFalse(e.execute("project.meta value=x").ok)
    }

    @Test fun viewZoomClamps() {
        val (e, _) = freshEngine()
        e.execute("view.zoom v=100")
        assertEquals(8f, e.state.timelineZoom, 0f)
        e.execute("view.zoom v=0.001")
        assertEquals(0.2f, e.state.timelineZoom, 0f)
    }

    @Test fun muteToggleAndResolveByName() {
        val (e, _) = populated()
        e.execute("clip.mute id=Music on=true")
        assertTrue(e.state.project.clip("aud1")!!.muted)
        e.execute("clip.select id=vid") // prefix match vid1
        assertNotNull(e.state.selected)
        e.execute("clip.mute") // selected = vid1
        assertTrue(e.state.project.clip("vid1")!!.muted)
    }
}
