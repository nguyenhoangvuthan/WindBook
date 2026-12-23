package dev.kent.windbook.learning.reading

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kent.windbook.R
import dev.kent.windbook.core.model.reading.QuestionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BothLanguages(val en: String, val vi: String) {
    val shown: String @Composable get() = if (LocalConfiguration.current.locales[0].language == "vi") vi else en
}

data class LessonItem(val prompt: String, val options: List<String>, val answer: String, val explain: BothLanguages)

/** How to handle one question type, with an example on the invented [text]. */
data class ReadingLesson(
    val asked: BothLanguages,
    val method: List<BothLanguages>,
    val traps: List<BothLanguages>,
    val text: List<String>,
    val items: List<LessonItem>,
)

object ReadingLessons {
    fun load(context: Context): Map<QuestionType, ReadingLesson> {
        val root = JSONObject(context.assets.open("learn/reading-lessons.json").bufferedReader().use { it.readText() })
        return QuestionType.entries.filter { root.has(it.name) }.associateWith { lesson(root.getJSONObject(it.name)) }
    }

    private fun lesson(json: JSONObject) = ReadingLesson(
        both(json.getJSONObject("asked")),
        json.getJSONArray("method").objects().map(::both),
        json.getJSONArray("traps").objects().map(::both),
        json.getJSONArray("text").strings(),
        json.getJSONArray("items").objects().map {
            LessonItem(it.getString("prompt"), it.getJSONArray("options").strings(), it.getString("answer"), both(it.getJSONObject("explain")))
        },
    )

    private fun both(json: JSONObject) = BothLanguages(json.getString("en"), json.getString("vi"))
    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }
    private fun JSONArray.strings() = List(length()) { getString(it) }
}

@Composable
fun ReadingLessonRoute(type: QuestionType, onBack: () -> Unit) {
    val context = LocalContext.current
    val lesson by produceState<ReadingLesson?>(null, type) { value = withContext(Dispatchers.IO) { ReadingLessons.load(context)[type] } }
    lesson?.let { ReadingLessonScreen(type, it, onBack) } ?: ReadingPage(stringResource(type.labelRes()), onBack) {}
}

@Composable
internal fun ReadingLessonScreen(type: QuestionType, lesson: ReadingLesson, onBack: () -> Unit) =
    ReadingPage(stringResource(type.labelRes()), onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SectionHeading(stringResource(R.string.reading_lesson_asked)) }
            item { Text(lesson.asked.shown) }
            item { SectionHeading(stringResource(R.string.reading_lesson_method)) }
            itemsIndexed(lesson.method) { index, step -> Text("${index + 1}. ${step.shown}") }
            item { SectionHeading(stringResource(R.string.reading_lesson_traps)) }
            items(lesson.traps) { Text("• ${it.shown}") }
            item { SectionHeading(stringResource(R.string.reading_lesson_example)) }
            items(lesson.text) { ReadingCard { Text(it, style = PassageStyle) } }
            items(lesson.items) { item ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.prompt, style = MaterialTheme.typography.titleMedium)
                    item.options.forEachIndexed { index, text -> Text(option(index, text)) }
                    Text(stringResource(R.string.reading_lesson_answer, item.answer), color = MaterialTheme.colorScheme.primary)
                    Text(item.explain.shown, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
