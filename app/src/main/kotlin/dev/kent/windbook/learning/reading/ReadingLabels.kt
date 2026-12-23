package dev.kent.windbook.learning.reading

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kent.windbook.R
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.Passage
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.core.model.reading.builtInNumber
import dev.kent.windbook.ui.icons.WindBookIcons

internal fun QuestionType.labelRes(): Int = when (this) {
    QuestionType.TFNG -> R.string.reading_type_tfng
    QuestionType.CHOICE -> R.string.reading_type_choice
    QuestionType.COMPLETION -> R.string.reading_type_completion
    QuestionType.HEADING -> R.string.reading_type_heading
}

/** The number of a test that comes with the app, in the language of the app, or the title of an imported one. */
@Composable
internal fun ReadingTest.name(): String = builtInNumber?.let { stringResource(R.string.reading_test_number, it) } ?: title

/** The name of the subject [source] of a built-in passage. Null for an imported passage, which names its book. */
internal fun topicRes(source: String): Int? = when (source) {
    "cities" -> R.string.reading_topic_cities
    "work" -> R.string.reading_topic_work
    "mind" -> R.string.reading_topic_mind
    "nature" -> R.string.reading_topic_nature
    "history" -> R.string.reading_topic_history
    "technology" -> R.string.reading_topic_technology
    "health" -> R.string.reading_topic_health
    "science" -> R.string.reading_topic_science
    "education" -> R.string.reading_topic_education
    "space" -> R.string.reading_topic_space
    "money" -> R.string.reading_topic_money
    "language" -> R.string.reading_topic_language
    else -> null
}

@Composable
internal fun Passage.topic(): String = topicRes(source)?.let { stringResource(it) } ?: source

/** "Test 1 · Full test", or the passage or question type of an exercise. */
@Composable
internal fun Attempt.label(): String = test.name() + " · " + when (val covered = scope) {
    Scope.Full -> stringResource(R.string.reading_full_label)
    is Scope.OnePassage -> test.passages.firstOrNull { it.id == covered.id }?.title.orEmpty()
    is Scope.OneType -> stringResource(covered.type.labelRes())
}

@Composable
internal fun Score.label(): String =
    if (total == 0) stringResource(R.string.reading_none_counted) else stringResource(R.string.reading_score, correct, total)

@Composable
internal fun clock(millis: Long): String = stringResource(R.string.speak_clock, millis / 60_000, millis / 1_000 % 60)

@Composable
internal fun SectionHeading(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.padding(top = 8.dp).semantics { heading() })

@Composable
internal fun ReadingCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(12.dp), content = content)
    }

/** A question with a confirming action named [confirm]. */
@Composable
internal fun AskDialog(text: String, confirm: String, dismiss: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    text = { Text(text) },
    confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss) } },
)

/** A full-screen page with a back button; tabs are hidden on these screens. */
@Composable
internal fun ReadingPage(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(WindBookIcons.Back, contentDescription = stringResource(R.string.back)) }
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(end = 16.dp).semantics { heading() })
                actions()
            }
            content()
        }
    }
