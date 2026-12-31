package com.jadoonstudio.x.core

import com.jadoonstudio.x.agents.BillingGroup
import com.jadoonstudio.x.agents.Providers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProFeaturesTest {

    @Test fun catalogsMatchTargetCounts() {
        assertEquals(6, Catalogs.RATIOS.size)
        assertEquals(16, Catalogs.BLENDS.size)
        assertEquals(16, Catalogs.SHAPES.size)
        assertEquals(10, Catalogs.MASKS.size)
        assertEquals(14, Catalogs.ANIMS.size)
        assertEquals(101, Luts.all.size)
        assertEquals(100, Catalogs.FX_PRESETS.size)
        assertEquals(101, Catalogs.TRANSITIONS.size)
        assertEquals(100, Catalogs.SFX_PRESETS.size)
        assertEquals(100, Catalogs.AUDIO_PRESETS.size)
        assertEquals(10, EASING_PRESETS.size)
        assertTrue(Catalogs.FONTS.size >= 100)
    }

    @Test fun providersIncludeFreeFreeLimitPaidAndVideoAi() {
        assertTrue(Providers.presets.size >= 50)
        assertTrue(Providers.byGroup(BillingGroup.FREE).isNotEmpty())
        assertTrue(Providers.byGroup(BillingGroup.FREE_LIMIT).isNotEmpty())
        assertTrue(Providers.byGroup(BillingGroup.PAID).isNotEmpty())
        assertTrue(Providers.byGroup(BillingGroup.VIDEO_AI).isNotEmpty())
        assertEquals(Providers.presets.size, Providers.presets.map { it.id }.distinct().size)
    }

    @Test fun typoCorrectorBypassesExactValidCommands() {
        assertNull(TypoCorrector.repair("clip.split"))
        assertNull(TypoCorrector.repair("audio.eq low=2 mid=0 high=3"))
        assertNull(TypoCorrector.repair("project.ratio ratio=9:16"))
    }

    @Test fun typoCorrectorRepairsAliasesAndTyposSilently() {
        assertEquals("clip.split", TypoCorrector.repair("split"))
        assertEquals("project.ratio ratio=9:16", TypoCorrector.repair("ratio 9:16"))
        assertEquals("clip.color lut=cinema-pro", TypoCorrector.repair("lut cinema-pro"))
        assertEquals("sfx.add preset=whoosh-tight", TypoCorrector.repair("sfx whoosh-tight"))
        assertNotNull(TypoCorrector.repair("clpi.slit"))
        assertNotNull(TypoCorrector.repair("clip.trnsform scale=1.2"))
    }

    @Test fun engineExecutesProAudioVfxMarkersAndSfx() {
        val e = Engine(FakeHost())
        assertTrue(e.execute("project.ratio ratio=9:16").ok)
        assertTrue(e.execute("project.bg hex=#07030D").ok)
        assertTrue(e.execute("project.fps v=60").ok)
        assertEquals(60, e.state.project.fps)

        assertTrue(e.execute("clip.add kind=text text=\"Hello\" dur=4000").ok)
        assertTrue(e.execute("clip.blend mode=screen").ok)
        assertTrue(e.execute("clip.mask shape=circle feather=8 radius=24").ok)
        assertTrue(e.execute("clip.fx preset=rgb-split-mid").ok)
        assertTrue(e.execute("clip.vfx hue=15 blur=2 vignette=35 sharpen=20 grain=10").ok)
        assertTrue(e.execute("clip.chroma on=true hex=#00FF00 tol=35 feather=10 spill=40").ok)
        assertTrue(e.execute("clip.transition in=slide-l-smooth out=fade-fast dur=500").ok)
        assertTrue(e.execute("clip.anim anim=pop").ok)

        assertTrue(e.execute("sfx.add preset=whoosh-tight").ok)
        assertTrue(e.execute("audio.eq low=2 mid=-1 high=3").ok)
        assertTrue(e.execute("audio.pan v=-25").ok)
        assertTrue(e.execute("audio.isolate mode=voice").ok)
        assertTrue(e.execute("timeline.beats bpm=120 count=8").ok)
        assertEquals(8, e.state.project.markers.size)
        assertTrue(e.execute("marker.clear").ok)
        assertEquals(0, e.state.project.markers.size)
    }

    @Test fun exportCommandSetAndAiPromptAreNonEmpty() {
        val all = CommandRegistry.exportCommandSet()
        assertTrue(all.lines().size == CommandRegistry.specs.size)
        val prompt = CommandRegistry.externalAiPrompt()
        assertTrue(prompt.contains("clip.split"))
        assertTrue(prompt.contains("sfx.add"))
    }
}

