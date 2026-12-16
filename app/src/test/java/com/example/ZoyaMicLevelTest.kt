package com.example

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoyaMicLevelTest {

    @After
    fun tearDown() {
        ZoyaStateManager.updateState(ZoyaState.OFFLINE)
    }

    @Test
    fun `mic level stays zero when not listening`() {
        ZoyaStateManager.updateState(ZoyaState.IDLE)
        val loudSamples = ShortArray(256) { 10000 }

        ZoyaStateManager.updateMicLevelFromPcm(loudSamples, loudSamples.size)

        assertEquals(0f, ZoyaStateManager.micLevel.value, 0.0001f)
    }

    @Test
    fun `mic level increases with louder PCM frames in listening state and resets on state change`() {
        ZoyaStateManager.updateState(ZoyaState.LISTENING)

        val quietSamples = ShortArray(256) { 20 }
        ZoyaStateManager.updateMicLevelFromPcm(quietSamples, quietSamples.size)
        val quietLevel = ZoyaStateManager.micLevel.value
        assertEquals(0f, quietLevel, 0.0001f)

        val speechSamples = ShortArray(256) { 4000 }
        ZoyaStateManager.updateMicLevelFromPcm(speechSamples, speechSamples.size)
        val speechLevel = ZoyaStateManager.micLevel.value
        assertTrue("Expected positive micLevel for speech, got $speechLevel", speechLevel in 0.3f..1.0f)

        ZoyaStateManager.updateState(ZoyaState.SPEAKING)
        assertEquals(0f, ZoyaStateManager.micLevel.value, 0.0001f)
    }
}
