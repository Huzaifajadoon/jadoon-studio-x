package com.jadoonstudio.x.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectCodecV2Test {

    @Test
    fun roundTripPreservesAllV2Fields() {
        val marker = TimelineMarker(id = "m1", timeMs = 2500L, label = "Beat Drop", colorHex = "#9B5CFF")
        val clip = Clip(
            id = "c1",
            trackId = "V1",
            kind = ClipKind.TEXT,
            name = "Hero Title",
            uri = null,
            startMs = 500L,
            durationMs = 3000L,
            sourceOffsetMs = 100L,
            speed = 1.5f,
            volume = 0.8f,
            muted = true,
            pan = -40f,
            fadeInMs = 250L,
            fadeOutMs = 300L,
            eqLow = 3f,
            eqMid = -2f,
            eqHigh = 4f,
            audioPreset = "podcast",
            isolateMode = "voice",
            sfxPreset = "whoosh",
            text = "Jadoon Studio X",
            textColorHex = "#F8F5FF",
            bgColorHex = "#160C28",
            fontSizeSp = 42f,
            fontFamily = "Serif",
            fontWeight = 800,
            bold = true,
            textAlign = "left",
            letterSpacing = 2.5f,
            lineHeight = 1.35f,
            shadowBlur = 8f,
            glowBlur = 12f,
            glowColorHex = "#9B5CFF",
            strokeWidth = 3f,
            strokeColorHex = "#000000",
            shapeType = "pill",
            shapeColorHex = "#9B5CFF",
            blendMode = "screen",
            mask = "circle",
            maskFeather = 10f,
            cornerRadius = 18f,
            hue = 25f,
            blur = 4f,
            vignette = 35f,
            sharpen = 20f,
            grain = 15f,
            temperature = 18f,
            tint = -12f,
            fxPreset = "cinematic",
            chromaEnabled = true,
            chromaHex = "#00FF00",
            chromaTolerance = 45f,
            chromaFeather = 14f,
            chromaSpill = 30f,
            transitionIn = "slide-up",
            transitionOut = "fade",
            transitionDurMs = 600L,
            anim = "bounce",
            groupId = "grp_intro",
            kfCurve = listOf(0.2f, 0.8f, 0.4f, 1.0f),
            kfs = listOf(Keyframe(0f, 0f, 0f, 1f, 0f, 1f), Keyframe(1f, 0.1f, -0.1f, 1.2f, 5f, 0.9f))
        )
        val project = Project(
            id = "p1",
            name = "Phase 2 Test",
            ratioW = 9,
            ratioH = 16,
            fps = 60,
            bgHex = "#07030D",
            snapEnabled = false,
            clips = listOf(clip),
            markers = listOf(marker),
            meta = mapOf("author" to "huzaifa")
        )

        val encoded = ProjectCodec.encode(project)
        val decoded = ProjectCodec.decode(encoded)

        assertEquals(60, decoded.fps)
        assertEquals("#07030D", decoded.bgHex)
        assertEquals(false, decoded.snapEnabled)
        assertEquals(1, decoded.markers.size)
        assertEquals("Beat Drop", decoded.markers[0].label)

        val c = decoded.clips.first()
        assertEquals(-40f, c.pan)
        assertEquals(250L, c.fadeInMs)
        assertEquals(300L, c.fadeOutMs)
        assertEquals(3f, c.eqLow)
        assertEquals("podcast", c.audioPreset)
        assertEquals("voice", c.isolateMode)
        assertEquals("whoosh", c.sfxPreset)
        assertEquals("Serif", c.fontFamily)
        assertEquals(800, c.fontWeight)
        assertEquals("left", c.textAlign)
        assertEquals(12f, c.glowBlur)
        assertEquals(3f, c.strokeWidth)
        assertEquals("pill", c.shapeType)
        assertEquals("circle", c.mask)
        assertEquals(25f, c.hue)
        assertEquals(18f, c.temperature)
        assertEquals(-12f, c.tint)
        assertEquals("cinematic", c.fxPreset)
        assertTrue(c.chromaEnabled)
        assertEquals("slide-up", c.transitionIn)
        assertEquals("fade", c.transitionOut)
        assertEquals(600L, c.transitionDurMs)
        assertEquals("grp_intro", c.groupId)
        assertEquals(2, c.kfs.size)
    }

    @Test
    fun decodesLegacyV1JsonSafely() {
        val v1 = """
            {"v":1,"id":"old1","name":"Legacy","ratioW":16,"ratioH":9,"tracks":[{"id":"V1","name":"Video 1","audio":false,"visible":true,"locked":false}],
             "clips":[{"id":"c1","trackId":"V1","kind":"TEXT","name":"Old","startMs":0,"durationMs":2000,"text":"Hi"}]}
        """.trimIndent()
        val p = ProjectCodec.decode(v1)
        assertEquals("Legacy", p.name)
        assertEquals(30, p.fps)
        assertTrue(p.snapEnabled)
        assertEquals("none", p.clips.first().lut)
        assertEquals("center", p.clips.first().textAlign)
        assertEquals("none", p.clips.first().mask)
    }
}

