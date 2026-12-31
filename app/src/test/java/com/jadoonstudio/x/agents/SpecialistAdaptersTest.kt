package com.jadoonstudio.x.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialistAdaptersTest {

    @Test
    fun buildsRunwayRequestWithVersionAndBearer() {
        val req = SpecialistAdapters.buildRunwayRequest("sk-test-123", "cinematic \"pan\"", "https://example.com/img.png", 5)
        assertEquals("https://api.dev.runwayml.com/v1/image_to_video", req.url)
        assertEquals("2024-11-06", req.headers["X-Runway-Version"])
        assertEquals("Bearer sk-test-123", req.headers["Authorization"])
        assertTrue(req.jsonBody!!.contains("\\\"pan\\\""))
    }

    @Test
    fun buildsElevenLabsRequestWithDefaultVoiceAndHeader() {
        val req = SpecialistAdapters.buildElevenLabsRequest("xi-secret", "", "Hello world")
        assertTrue(req.url.contains("/v1/text-to-speech/"))
        assertEquals("xi-secret", req.headers["xi-api-key"])
        assertEquals("audio/mpeg", req.headers["Accept"])
    }

    @Test
    fun buildsDeepgramAndAssemblyAndShotstackRequests() {
        val dg = SpecialistAdapters.buildDeepgramUrlRequest("dg-123", "https://example.com/a.mp3")
        assertTrue(dg.url.contains("detect_language=true"))
        assertEquals("Token dg-123", dg.headers["Authorization"])

        val aai = SpecialistAdapters.buildAssemblyAiRequest("aai-123", "https://example.com/a.mp3")
        assertEquals("https://api.assemblyai.com/v2/transcript", aai.url)
        assertEquals("aai-123", aai.headers["Authorization"])

        val ss = SpecialistAdapters.buildShotstackRequest("ss-123", "{\"tracks\":[]}")
        assertEquals("https://api.shotstack.io/edit/v1/render", ss.url)
        assertEquals("ss-123", ss.headers["x-api-key"])
    }
}

