package com.jadoonstudio.x.core

/**
 * Single source of truth for all editor asset catalogs — synced with hzf-tv
 * web libraries plus mobile-native extras. Pure Kotlin, zero Android deps.
 */
data class FxPreset(val id: String, val label: String, val base: String, val level: Int)
data class TransitionPreset(val id: String, val label: String, val base: String, val speed: String)
data class SfxPreset(val id: String, val label: String, val freqHz: Float, val durationSec: Float, val wave: String)
data class AudioPreset(val id: String, val label: String, val lowDb: Float, val midDb: Float, val highDb: Float, val gain: Float)
data class AiRecipe(val id: String, val label: String, val description: String, val commands: List<String>)
data class RatioPreset(val id: String, val label: String, val w: Int, val h: Int)

object Catalogs {
    val RATIOS: List<RatioPreset> = listOf(
        RatioPreset("9:16", "9:16 Reel", 9, 16),
        RatioPreset("16:9", "16:9 YouTube", 16, 9),
        RatioPreset("1:1", "1:1 Square", 1, 1),
        RatioPreset("4:5", "4:5 Portrait", 4, 5),
        RatioPreset("21:9", "21:9 Cinema", 21, 9),
        RatioPreset("3:4", "3:4 Story", 3, 4)
    )

    val FPS_LIST: List<Int> = listOf(24, 25, 30, 48, 50, 60)

    val BLENDS: List<String> = listOf(
        "source-over", "multiply", "screen", "overlay", "darken", "lighten",
        "color-dodge", "color-burn", "hard-light", "soft-light", "difference",
        "exclusion", "hue", "saturation", "color", "luminosity"
    )

    val SHAPES: List<String> = listOf(
        "rect", "roundrect", "circle", "ellipse", "triangle", "diamond",
        "pentagon", "hexagon", "octagon", "star", "heart", "arrow",
        "badge", "pill", "frame", "cross"
    )

    val MASKS: List<String> = listOf(
        "none", "circle", "ellipse", "roundrect", "diamond",
        "triangle", "hexagon", "star", "heart", "inset"
    )

    val ANIMS: List<String> = listOf(
        "none", "fade", "pop", "slide-up", "slide-down", "slide-left",
        "slide-right", "zoom-in", "zoom-out", "spin", "bounce", "pulse",
        "tilt-in", "glitch"
    )

    val FONTS: List<String> = listOf(
        "Inter", "Roboto", "Poppins", "Montserrat", "Oswald", "Raleway", "Lato",
        "Nunito", "Ubuntu", "Playfair Display", "Merriweather", "Bebas Neue",
        "Anton", "Archivo Black", "Space Grotesk", "DM Sans", "Work Sans",
        "Plus Jakarta Sans", "Syne", "Outfit", "Manrope", "Rubik", "Kanit",
        "Barlow", "Barlow Condensed", "Teko", "Cinzel", "Abril Fatface",
        "Righteous", "Lobster", "Pacifico", "Dancing Script", "Great Vibes",
        "Caveat", "Shadows Into Light", "Permanent Marker", "Fredoka",
        "Quicksand", "Comfortaa", "Josefin Sans", "Bitter", "Lora",
        "Crimson Text", "Libre Baskerville", "Cormorant Garamond", "PT Serif",
        "Source Serif 4", "Fira Sans", "Open Sans", "Noto Sans", "Heebo",
        "Hind", "Mulish", "Karla", "Inconsolata", "JetBrains Mono", "Fira Code",
        "Source Code Pro", "Space Mono", "IBM Plex Mono", "IBM Plex Sans",
        "Bungee", "Russo One", "Chakra Petch", "Orbitron", "Exo 2", "Rajdhani",
        "Saira", "Audiowide", "Press Start 2P", "Silkscreen", "Titan One",
        "Luckiest Guy", "Alfa Slab One", "Patua One", "Bree Serif", "Arvo",
        "Roboto Slab", "Slabo 27px", "Vollkorn", "Domine", "Spectral",
        "EB Garamond", "Tangerine", "Satisfy", "Sacramento", "Kaushan Script",
        "Yellowtail", "Amatic SC", "Indie Flower", "Patrick Hand",
        "Gloria Hallelujah", "Architects Daughter", "Kalam", "Handlee",
        "Courgette", "Acme", "Signika", "Asap", "Cabin", "Titillium Web",
        "Varela Round", "Dosis", "Catamaran"
    )

    private val FX_BASES = listOf(
        "Glow", "Blur", "RGB Split", "Sharpen", "Grain", "Vignette", "Invert",
        "Posterize", "Duotone", "Halftone", "Chroma", "Bloom", "Echo", "Shake",
        "Pulse", "Scanline", "CRT", "VHS", "Prism", "Lens"
    )
    val FX_PRESETS: List<FxPreset> = FX_BASES.flatMap { base ->
        listOf("Low", "Mid", "High", "Pro", "Max").mapIndexed { idx, lvl ->
            val id = "${base.lowercase().replace(' ', '-')}-${lvl.lowercase()}"
            FxPreset(id = id, label = "$base $lvl", base = base.lowercase(), level = idx + 1)
        }
    }

    private val TR_BASES = listOf(
        "Cut", "Fade", "Slide L", "Slide R", "Slide U", "Slide D", "Zoom In",
        "Zoom Out", "Spin", "Flip X", "Flip Y", "Wipe L", "Wipe R", "Blur",
        "Flash", "Glitch", "Whip", "Iris", "Push", "Dissolve"
    )
    val TRANSITIONS: List<TransitionPreset> = listOf(
        TransitionPreset("none", "None", "none", "")
    ) + TR_BASES.flatMap { base ->
        listOf("Fast", "Smooth", "Bounce", "Slow", "Snap").map { sp ->
            val id = "${base.lowercase().replace(' ', '-')}-${sp.lowercase()}"
            TransitionPreset(id = id, label = "$base $sp", base = base.lowercase(), speed = sp.lowercase())
        }
    }

    private val SFX_BASES = listOf(
        "Whoosh", "Riser", "Impact", "Click", "Pop", "Boom", "Ding", "Swish",
        "Glitch", "Swoosh", "Sub Drop", "Laser", "Snap", "Shutter", "Blip",
        "Pulse", "Bell", "Swipe", "Spark", "Chime"
    )
    private val SFX_WAVES = listOf("sine", "triangle", "sawtooth", "square")
    val SFX_PRESETS: List<SfxPreset> = SFX_BASES.flatMapIndexed { i, base ->
        listOf("Soft", "Tight", "Deep", "Bright", "Epic").mapIndexed { j, v ->
            val id = "${base.lowercase().replace(' ', '-')}-${v.lowercase()}"
            SfxPreset(
                id = id,
                label = "$base $v",
                freqHz = 120f + i * 55f + j * 40f,
                durationSec = 0.14f + j * 0.14f,
                wave = SFX_WAVES[i % SFX_WAVES.size]
            )
        }
    }

    private val AP_BASES = listOf(
        "Studio Voice", "Podcast", "Bass Boost", "Crisp", "Warm", "Radio",
        "Phone", "Hall", "Room", "Cinema", "Lo-Fi", "Vocal Pop", "Deep",
        "Bright", "De-Ess", "Punchy", "Airy", "Sub", "Clear", "Flat"
    )
    val AUDIO_PRESETS: List<AudioPreset> = AP_BASES.flatMapIndexed { i, base ->
        listOf("1", "2", "3", "4", "5").mapIndexed { j, v ->
            val id = "${base.lowercase().replace(' ', '-')}-$v"
            AudioPreset(
                id = id,
                label = "$base $v",
                lowDb = (((i + j) % 7) - 2).toFloat(),
                midDb = (((i * 2 - j) % 5) - 2).toFloat(),
                highDb = (((i + j * 2) % 7) - 3).toFloat(),
                gain = (85 + j * 5) / 100f
            )
        }
    }

    val AI_RECIPES: List<AiRecipe> = listOf(
        AiRecipe(
            "viral-hook",
            "Viral 9:16 Hook",
            "Vertical reel + bold hook title + pop anim + whoosh SFX",
            listOf(
                "project.ratio ratio=9:16",
                "project.bg hex=#160C28",
                "clip.add kind=text text=\"STOP SCROLLING\" dur=3000",
                "clip.text size=56 color=#FFFFFF bold=true glow=24",
                "clip.anim anim=pop",
                "kf.easing preset=smooth",
                "sfx.add preset=whoosh-tight"
            )
        ),
        AiRecipe(
            "cinematic",
            "Cinematic Grade",
            "Cinema Pro LUT + vignette + smooth fades",
            listOf(
                "clip.color lut=cinema-pro contrast=1.14 saturation=0.92",
                "clip.vfx vignette=38",
                "clip.fade dir=in dur=400",
                "clip.fade dir=out dur=500",
                "kf.easing preset=ease-in-out"
            )
        ),
        AiRecipe(
            "podcast",
            "Clean Podcast Polish",
            "16:9 + Studio Voice EQ + loudness normalize + title card",
            listOf(
                "project.ratio ratio=16:9",
                "audio.preset preset=studio-voice-1",
                "audio.normalize target=-14",
                "clip.add kind=text text=\"EPISODE 01\" dur=3500",
                "clip.text size=48 color=#F8F5FF bg=#160C28 bold=true",
                "clip.anim anim=slide-up"
            )
        ),
        AiRecipe(
            "cyber-intro",
            "Neon Cyber Intro",
            "Purple cyber theme + RGB split FX + glitch anim + laser SFX",
            listOf(
                "project.bg hex=#07030D",
                "clip.add kind=text text=\"NEXT LEVEL\" dur=3000",
                "clip.text size=54 color=#D6BCFF bold=true glow=32",
                "clip.fx preset=rgb-split-mid",
                "clip.anim anim=glitch",
                "kf.easing preset=overshoot",
                "sfx.add preset=laser-bright"
            )
        ),
        AiRecipe(
            "beat-sync",
            "120 BPM Beat Reel",
            "Adds snap markers every beat for fast music cuts",
            listOf(
                "project.ratio ratio=9:16",
                "timeline.snap on=true",
                "timeline.beats bpm=120 count=16",
                "clip.color lut=punch-pro"
            )
        )
    )

    fun findSfx(query: String): SfxPreset? {
        val q = query.trim().lowercase().replace(' ', '-')
        return SFX_PRESETS.firstOrNull { it.id == q || it.id.startsWith(q) || it.label.lowercase().contains(query.trim().lowercase()) }
    }

    fun findAudioPreset(query: String): AudioPreset? {
        val q = query.trim().lowercase().replace(' ', '-')
        return AUDIO_PRESETS.firstOrNull { it.id == q || it.id.startsWith(q) || it.label.lowercase().contains(query.trim().lowercase()) }
    }

    fun findFx(query: String): FxPreset? {
        val q = query.trim().lowercase().replace(' ', '-')
        return FX_PRESETS.firstOrNull { it.id == q || it.id.startsWith(q) || it.label.lowercase().contains(query.trim().lowercase()) }
    }

    fun findTransition(query: String): TransitionPreset? {
        val q = query.trim().lowercase().replace(' ', '-')
        return TRANSITIONS.firstOrNull { it.id == q || it.id.startsWith(q) || it.label.lowercase().contains(query.trim().lowercase()) }
    }
}

