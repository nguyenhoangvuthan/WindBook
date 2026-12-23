package dev.kent.windbook.learning.grammar

import android.content.Context
import dev.kent.windbook.core.model.grammar.Bilingual
import dev.kent.windbook.core.model.grammar.Example
import dev.kent.windbook.core.model.grammar.Exercise
import dev.kent.windbook.core.model.grammar.ExerciseKind
import dev.kent.windbook.core.model.grammar.GrammarLevel
import dev.kent.windbook.core.model.grammar.Lesson
import dev.kent.windbook.core.model.grammar.Mistake
import org.json.JSONArray
import org.json.JSONObject

/** Reads the lessons that come with the app, packed by tools/grammar/pack.py in the order they are shown. */
object GrammarLessons {
    fun read(context: Context): List<Lesson> {
        val root = JSONObject(context.assets.open("learn/grammar.json").bufferedReader().use { it.readText() })
        return root.getJSONArray("lessons").objects().map(::lesson)
    }

    private fun lesson(json: JSONObject) = Lesson(
        json.getString("id"), GrammarLevel.valueOf(json.getString("level")), both(json.getJSONObject("title")), json.getString("pattern"),
        json.getJSONArray("rule").objects().map(::both),
        json.getJSONArray("examples").objects().map { Example(it.getString("text"), it.getString("vi")) },
        json.getJSONArray("mistakes").objects().map { Mistake(it.getString("wrong"), it.getString("right"), both(it.getJSONObject("why"))) },
        json.getJSONArray("exercises").objects().map(::exercise),
    )

    private fun exercise(json: JSONObject) = Exercise(
        json.getString("id"), ExerciseKind.valueOf(json.getString("kind")), json.getString("prompt"), json.optString("wrong"), json.optString("hint"),
        json.optJSONArray("options")?.strings().orEmpty(), json.getJSONArray("answers").strings(), both(json.getJSONObject("explain")),
    )

    private fun both(json: JSONObject) = Bilingual(json.getString("en"), json.getString("vi"))
    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
    private fun JSONArray.strings() = List(length()) { getString(it) }
}
