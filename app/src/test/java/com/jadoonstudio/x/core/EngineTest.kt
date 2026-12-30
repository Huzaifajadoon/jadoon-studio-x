package com.jadoonstudio.x.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {

    private fun populated(): Pair<Engine, FakeHost> {
        val (e, h) = freshEngine()
        e.adoptProject(populatedProject())
        return e to h
    }

    @Test fun undoRedoRestoresProject() {
        val (e, _) = freshEngine()
        val original = e.state.project.name
        e.execute("project.rename name=\"Changed\"")
        assertEquals("Changed", e.state.project.name)
        assertTrue(e.execute("undo").ok)
        assertEquals(original, e.state.project.name)
        assertTrue(e.execute("redo").ok)
        assertEquals("Changed", e.state.project.name)
    }

    @Test fun undoOnEmptyHistoryFails() {
        val (e, _) = freshEngine()
        assertFalse(e.execute("undo").ok)
        assertFalse(e.execute("redo").ok)
    }

    @Test fun splitMath() {
        val (e, _) = populated()
        assertTrue(e.execute("clip.split id=vid1 at=2500").ok)
        val left = e.state.project.clip("vid1")!!
        assertEquals(2500L, left.durationMs)
        val right = e.state.project.clips.first { it.id != "vid1" && it.name == "A" }
        assertEquals(2500L, right.startMs)
        assertEquals(3500L, right.durationMs)
        assertEquals(2500L, right.sourceOffsetMs)
    }

    @Test fun splitSpeedAdjustsSourceOffset() {
        val (e, _) = populated()
        e.execute("clip.speed id=vid1 v=2")
        e.execute("clip.split id=vid1 at=2000")
        val right = e.state.project.clips.first { it.id != "vid1" && it.name == "A" }
        assertEquals(4000L, right.sourceOffsetMs) // 2000ms timeline * 2x speed
    }

    @Test fun splitRequiresPointInsideClip() {
        val (e, _) = populated()
        assertFalse(e.execute("clip.split id=vid1 at=10").ok)
        assertFalse(e.execute("clip.split id=vid1 at=5990").ok)
        assertFalse(e.execute("clip.split id=vid1 at=9000").ok)
    }

    @Test fun trimAccountsForSpeed() {
        val (e, _) = populated()
        e.execute("clip.speed id=vid1 v=2")
        assertTrue(e.execute("clip.trim id=vid1 start=1000 end=5000").ok)
        val c = e.state.project.clip("vid1")!!
        assertEquals(1000L, c.sourceOffsetMs)
        assertEquals(2000L, c.durationMs) // (5000-1000)/2
    }

    @Test fun trimEndMustFollowStart() {
        val (e, _) = populated()
        assertFalse(e.execute("clip.trim id=vid1 start=2000 end=1000").ok)
    }

    @Test fun valueClamps() {
        val (e, _) = populated()
        e.execute("clip.speed id=vid1 v=10")
        assertEquals(4f, e.state.project.clip("vid1")!!.speed, 0f)
        e.execute("clip.speed id=vid1 v=0.01")
        assertEquals(0.25f, e.state.project.clip("vid1")!!.speed, 0f)
        e.execute("clip.volume id=vid1 v=5")
        assertEquals(2f, e.state.project.clip("vid1")!!.volume, 0f)
        e.execute("clip.transform id=vid1 scale=100")
        assertEquals(8f, e.state.project.clip("vid1")!!.scale, 0f)
        e.execute("clip.crop id=vid1 l=90")
        assertEquals(45f, e.state.project.clip("vid1")!!.cropL, 0f)
        e.execute("clip.color id=vid1 brightness=9")
        assertEquals(2.5f, e.state.project.clip("vid1")!!.brightness, 0f)
        e.execute("clip.resize id=vid1 dur=1")
        assertEquals(40L, e.state.project.clip("vid1")!!.durationMs)
        e.execute("clip.move id=vid1 start=-500")
        assertEquals(0L, e.state.project.clip("vid1")!!.startMs)
    }

    @Test fun unknownLutRejected() {
        val (e, _) = populated()
        assertFalse(e.execute("clip.color id=vid1 lut=does-not-exist").ok)
    }

    @Test fun gestureBatchIsOneUndoStep() {
        val (e, _) = freshEngine()
        val original = e.state.project.name
        e.beginBatch()
        e.execute("project.rename name=\"A\"")
        e.execute("project.rename name=\"B\"")
        e.execute("project.rename name=\"C\"")
        e.endBatch()
        assertEquals("C", e.state.project.name)
        e.execute("undo")
        assertEquals(original, e.state.project.name)
        assertFalse(e.execute("undo").ok)
    }

    @Test fun executeBatchIsOneUndoStep() {
        val (e, _) = populated()
        val before = e.state.project
        e.executeBatch(listOf("clip.volume id=aud1 v=0.2", "clip.mute id=aud1 on=true", "timeline.ripple"))
        e.execute("undo")
        assertEquals(before, e.state.project)
    }

    @Test fun macroRecordAndRun() {
        val (e, h) = freshEngine()
        val original = e.state.project.name
        e.execute("macro.record name=\"My Look\"")
        e.execute("project.rename name=\"Step1\"")
        e.execute("project.rename name=\"Step2\"")
        e.execute("play") // not EDITABLE — must not be recorded
        assertTrue(e.execute("macro.stop").ok)
        assertEquals(listOf("project.rename name=\"Step1\"", "project.rename name=\"Step2\""), h.macros().all()["My Look"])
        e.execute("undo"); e.execute("undo")
        assertEquals(original, e.state.project.name)
        assertTrue(e.execute("macro.run name=\"My Look\"").ok)
        assertEquals("Step2", e.state.project.name)
        e.execute("undo") // whole macro = one undo step
        assertEquals(original, e.state.project.name)
    }

    @Test fun macroMissingFails() {
        val (e, _) = freshEngine()
        assertFalse(e.execute("macro.run name=nope").ok)
        assertFalse(e.execute("macro.stop").ok)
    }

    @Test fun rippleClosesGaps() {
        val (e, _) = populated()
        assertTrue(e.execute("timeline.ripple").ok)
        assertEquals(0L, e.state.project.clip("vid1")!!.startMs)
        assertEquals(6000L, e.state.project.clip("vid2")!!.startMs)
    }

    @Test fun playheadSeekClampsToDuration() {
        val (e, h) = populated()
        e.execute("playhead.seek ms=999999")
        assertEquals(13000L, e.state.playheadMs)
        e.execute("playhead.nudge ms=-999999")
        assertEquals(0L, e.state.playheadMs)
        assertTrue(h.seeks.isNotEmpty())
    }

    @Test fun playheadEdgeNavigation() {
        val (e, _) = populated()
        e.execute("playhead.next")
        assertEquals(2500L, e.state.playheadMs) // title end
        e.execute("playhead.next")
        assertEquals(6000L, e.state.playheadMs) // vid1 end
        e.execute("playhead.next")
        assertEquals(8000L, e.state.playheadMs) // vid2 start
        e.execute("playhead.prev")
        assertEquals(6000L, e.state.playheadMs)
        e.execute("playhead.seek ms=13000")
        e.execute("playhead.next") // no further edge: falls back to duration
        assertEquals(13000L, e.state.playheadMs)
        e.execute("playhead.seek ms=0")
        e.execute("playhead.prev") // nothing before: falls back to 0
        assertEquals(0L, e.state.playheadMs)
    }

    @Test fun undoRestoresPlayheadViaHost() {
        val (e, h) = populated()
        e.execute("playhead.seek ms=4000")
        e.execute("project.rename name=\"X\"")
        e.execute("undo")
        assertEquals(4000L, h.seeks.last())
    }
}
