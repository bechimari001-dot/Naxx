package com.example

import com.example.wakeword.WakeWordPhraseMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeyZoyaWakeWordTest {

    @Test
    fun `extracts partial and final transcripts from Vosk JSON`() {
        assertEquals("hey max", WakeWordPhraseMatcher.extractTranscript("""{"partial" : "hey max"}"""))
        assertEquals("ok max", WakeWordPhraseMatcher.extractTranscript("""{"text" : "ok max"}"""))
        assertEquals("", WakeWordPhraseMatcher.extractTranscript(""))
        assertEquals("", WakeWordPhraseMatcher.extractTranscript("not-json"))
    }

    @Test
    fun `matches Hey Max and phonetic variants while rejecting distractors`() {
        assertTrue(WakeWordPhraseMatcher.isHeyMaxMatch("hey max"))
        assertTrue(WakeWordPhraseMatcher.isHeyMaxMatch("Hey Max!"))
        assertTrue(WakeWordPhraseMatcher.isHeyMaxMatch("hey macks"))
        assertTrue(WakeWordPhraseMatcher.isHeyMaxMatch("hey mac"))
        assertTrue(WakeWordPhraseMatcher.isHeyMaxMatch("ok max"))

        assertFalse(WakeWordPhraseMatcher.isHeyMaxMatch("[unk]"))
        assertFalse(WakeWordPhraseMatcher.isHeyMaxMatch("hey siri"))
        assertFalse(WakeWordPhraseMatcher.isHeyMaxMatch("hey google"))
        assertFalse(WakeWordPhraseMatcher.isHeyMaxMatch("hey alexa"))
        assertFalse(WakeWordPhraseMatcher.isHeyMaxMatch("hello"))
        assertFalse(WakeWordPhraseMatcher.isHeyMaxMatch(""))
    }
}
