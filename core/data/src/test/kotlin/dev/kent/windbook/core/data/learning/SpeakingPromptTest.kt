package dev.kent.windbook.core.data.learning

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpeakingPromptTest {
    @Test fun includesOnlyTheSelectedTextEnglishTaskAndExactTarget() {
        val passage = "They called it \"practice\"."
        val json = JSONObject(speakingRequest(passage, "Give an example.", 13))
        assertEquals(setOf("passage", "prompt", "targetBand"), json.keys().asSequence().toSet())
        assertEquals(passage, json.getString("passage"))
        assertEquals("6.5", json.getString("targetBand"))
        assertEquals("Give an example.", json.getString("prompt"))
    }
}
