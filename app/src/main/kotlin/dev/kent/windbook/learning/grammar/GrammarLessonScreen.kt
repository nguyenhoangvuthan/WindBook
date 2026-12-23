package dev.kent.windbook.learning.grammar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.model.grammar.Lesson
import dev.kent.windbook.learning.reading.PassageStyle
import dev.kent.windbook.learning.reading.ReadingCard
import dev.kent.windbook.learning.reading.ReadingPage
import dev.kent.windbook.learning.reading.SectionHeading

@Composable
fun GrammarLessonRoute(lessonId: String, onPractise: () -> Unit, onBack: () -> Unit) {
    val state by hiltViewModel<GrammarViewModel>().state.collectAsStateWithLifecycle()
    val lesson = state.lessons?.firstOrNull { it.id == lessonId }
    if (lesson == null) ReadingPage("", onBack) {} else GrammarLessonScreen(lesson, onPractise, onBack)
}

@Composable
internal fun GrammarLessonScreen(lesson: Lesson, onPractise: () -> Unit, onBack: () -> Unit) = ReadingPage(lesson.title.shown, onBack) {
    LessonText(lesson)
    BottomButton(stringResource(R.string.grammar_start), onClick = onPractise)
}

@Composable
internal fun BottomButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().padding(16.dp), enabled = enabled) { Text(text) }

/** Pattern, rule, examples and common mistakes; also shown from an exercise. */
@Composable
internal fun ColumnScope.LessonText(lesson: Lesson) =
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ReadingCard { Text(lesson.pattern, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) } }
        item { SectionHeading(stringResource(R.string.grammar_rule)) }
        items(lesson.rule) { Text(it.shown, style = MaterialTheme.typography.bodyLarge) }
        item { SectionHeading(stringResource(R.string.grammar_examples)) }
        items(lesson.examples) { example ->
            ReadingCard {
                Text(example.text, style = PassageStyle)
                Text(example.vi, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { SectionHeading(stringResource(R.string.grammar_mistakes)) }
        items(lesson.mistakes) { mistake ->
            ReadingCard {
                Text(stringResource(R.string.grammar_wrong_form, mistake.wrong), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.grammar_right_form, mistake.right), color = MaterialTheme.colorScheme.primary)
                Text(mistake.why.shown, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
