package dev.kent.windbook.core.data.learning

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LearningAnswerTest {
    private fun v2(vararg drop: String, override: Map<String, String> = emptyMap()): String {
        val json = JSONObject().put("meaning", "tính đến").put("phrase", "take sth into account · phrasal verb")
            .put("ipa", "/teɪk ... ɪntʊ əˈkaʊnt/").put("structure", "we + must + take").put("traps", "these costs: plural")
            .put("context", "Not enough context").put("translation", "Chúng ta phải tính đến các chi phí này.")
            .put("reply", "").put("words", JSONArray().put(JSONObject().put("term", "account").put("meaning", "sự tính đến")))
        drop.forEach { json.remove(it) }
        override.forEach { (k, v) -> json.put(k, v) }
        return json.toString()
    }

    @Test fun parsesVersionTwoAnswer() {
        val answer = LearningAnswer.parse(v2())
        assertEquals(2, answer.version)
        assertEquals("tính đến", answer.meaning)
        assertEquals("take sth into account · phrasal verb", answer.phrase)
        assertEquals("/teɪk ... ɪntʊ əˈkaʊnt/", answer.ipa)
        assertEquals("we + must + take", answer.structure)
        assertEquals("these costs: plural", answer.traps)
        assertEquals("Chúng ta phải tính đến các chi phí này.", answer.translation)
        assertEquals(listOf(LearningWord("account", "sự tính đến")), answer.words)
    }

    @Test fun versionTwoAllowsEmptyTrapsIpaAndReply() {
        val answer = LearningAnswer.parse(v2("ipa", "reply", override = mapOf("traps" to "")))
        assertEquals("", answer.traps); assertEquals("", answer.ipa); assertEquals("", answer.reply)
    }

    @Test fun versionTwoRejectsBlankMeaning() {
        assertTrue(runCatching { LearningAnswer.parse(v2(override = mapOf("meaning" to " "))) }.isFailure)
        assertTrue(runCatching { LearningAnswer.parse(v2("structure")) }.isFailure)
    }

    @Test fun versionTwoEnforcesFieldSizeLimit() {
        assertTrue(runCatching { LearningAnswer.parse(v2(override = mapOf("traps" to "x".repeat(12001)))) }.isFailure)
    }

    @Test fun parsesVersionOneAnswer() {
        val answer = LearningAnswer.parse("""{"translation":"Dịch","grammar":"Grammar","idioms":"None","context":"Unknown","words":[]}""")
        assertEquals(1, answer.version)
        assertEquals("Dịch", answer.translation); assertEquals("Grammar", answer.grammar); assertEquals("None", answer.idioms)
        assertEquals("", answer.meaning)
    }
}
