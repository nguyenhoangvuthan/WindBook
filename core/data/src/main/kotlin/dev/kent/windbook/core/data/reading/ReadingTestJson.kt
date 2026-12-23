package dev.kent.windbook.core.data.reading

import dev.kent.windbook.core.model.reading.NoteKind
import dev.kent.windbook.core.model.reading.Passage
import dev.kent.windbook.core.model.reading.Question
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.StudyNote
import org.json.JSONArray
import org.json.JSONObject

/** The file written by `tools/reading-tests/pack.py`. Decoding throws JSONException or IllegalArgumentException. */
object ReadingTestJson {
    const val FORMAT = 1

    fun encodeFile(tests: List<ReadingTest>): String =
        JSONObject().put("format", FORMAT).put("tests", JSONArray(tests.map(::toJson))).toString()

    fun encode(test: ReadingTest): String = toJson(test).toString()

    fun decode(text: String): ReadingTest = decode(JSONObject(text))

    fun decode(test: JSONObject) = ReadingTest(
        test.getString("id"), test.getInt("revision"), test.getString("title"), test.objects("passages") { passage ->
            Passage(
                passage.getString("id"), passage.getString("title"), passage.getString("source"), passage.strings("paragraphs"),
                passage.objects("questions", ::question),
                passage.objects("notes") {
                    StudyNote(NoteKind.valueOf(it.getString("kind")), it.getString("text"), it.getString("meaning_vi"), it.getString("sentence"))
                },
            )
        },
    )

    private fun question(json: JSONObject): Question {
        val explain = json.getJSONObject("explain")
        return Question(
            json.getString("id"), QuestionType.valueOf(json.getString("type")), json.getString("prompt"), json.strings("options"),
            json.strings("answers"), json.getString("evidence"), explain.getString("en"), explain.getString("vi"),
        )
    }

    private fun toJson(test: ReadingTest) = JSONObject().put("id", test.id).put("revision", test.revision).put("title", test.title)
        .put("passages", JSONArray(test.passages.map { passage ->
            JSONObject().put("id", passage.id).put("title", passage.title).put("source", passage.source)
                .put("paragraphs", JSONArray(passage.paragraphs))
                .put("questions", JSONArray(passage.questions.map {
                    JSONObject().put("id", it.id).put("type", it.type.name).put("prompt", it.prompt).put("options", JSONArray(it.options))
                        .put("answers", JSONArray(it.answers)).put("evidence", it.evidence)
                        .put("explain", JSONObject().put("en", it.explainEn).put("vi", it.explainVi))
                }))
                .put("notes", JSONArray(passage.notes.map {
                    JSONObject().put("kind", it.kind.name).put("text", it.text).put("meaning_vi", it.meaningVi).put("sentence", it.sentence)
                }))
        }))

    private fun <T> JSONObject.objects(name: String, read: (JSONObject) -> T): List<T> =
        getJSONArray(name).let { array -> List(array.length()) { read(array.getJSONObject(it)) } }

    private fun JSONObject.strings(name: String): List<String> =
        getJSONArray(name).let { array -> List(array.length()) { array.getString(it) } }
}
