package dev.kent.windbook.learning.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.FULL_TEST_MILLIS
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.core.model.reading.builtInNumber
import dev.kent.windbook.ui.components.Pill
import java.text.DateFormat
import java.util.Date

internal const val READING_HOME_TAG = "reading-home"

data class ReadingHomeActions(
    val onLesson: (QuestionType) -> Unit,
    val onNotes: (testId: String, passageId: String) -> Unit,
    val onStart: (testId: String, scope: Scope) -> Unit,
    val onResume: (attemptId: String) -> Unit,
    val onDiscard: (attemptId: String) -> Unit,
    val onResult: (attemptId: String) -> Unit,
    val onDeleteTest: (testId: String) -> Unit,
)

@Composable
fun ReadingHomeRoute(
    onLesson: (QuestionType) -> Unit,
    onNotes: (String, String) -> Unit,
    onAttempt: (String) -> Unit,
    onResult: (String) -> Unit,
    viewModel: ReadingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(viewModel) { viewModel.opened.collect(onAttempt) }
    ReadingHome(state, ReadingHomeActions(
        onLesson = onLesson, onNotes = onNotes, onStart = viewModel::start,
        onResume = onAttempt, onDiscard = viewModel::discard, onResult = onResult, onDeleteTest = viewModel::deleteTest,
    ))
}

@Composable
internal fun ReadingHome(state: ReadingHomeState, actions: ReadingHomeActions) {
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().testTag(READING_HOME_TAG),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.unfinished, key = { "unfinished-${it.id}" }) { UnfinishedCard(it, actions.onResume) { discarding = it.id } }
        item { SectionHeading(stringResource(R.string.reading_tests)) }
        if (state.unavailable) item {
            Text(stringResource(R.string.reading_unavailable), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.tests.orEmpty().sortedBy { it.builtInNumber ?: Int.MAX_VALUE }, key = { "test-${it.id}" }) { test ->
            val newest = state.finished.firstOrNull { (attempt, _) -> attempt.test.id == test.id && attempt.scope == Scope.Full }
            TestCard(test, newest?.second, actions) { deleting = test.id }
        }
        item { SectionHeading(stringResource(R.string.reading_how)) }
        item { ReadingCard { for (type in QuestionType.entries) Link(stringResource(type.labelRes())) { actions.onLesson(type) } } }
        if (state.finished.isNotEmpty()) {
            item { SectionHeading(stringResource(R.string.reading_results)) }
            items(state.finished, key = { "result-${it.first.id}" }) { (attempt, score) -> FinishedAttempt(attempt, score, actions.onResult) }
        }
    }
    discarding?.let { id ->
        AskDialog(stringResource(R.string.reading_discard_confirm), stringResource(R.string.reading_discard), stringResource(R.string.cancel),
            onConfirm = { discarding = null; actions.onDiscard(id) }, onDismiss = { discarding = null })
    }
    deleting?.let { id ->
        AskDialog(stringResource(R.string.reading_delete_confirm), stringResource(R.string.reading_delete_test), stringResource(R.string.cancel),
            onConfirm = { deleting = null; actions.onDeleteTest(id) }, onDismiss = { deleting = null })
    }
}

@Composable
private fun Link(label: String, onClick: () -> Unit) =
    // Without side padding the usual round button shape would cut off the corners of a long text.
    TextButton(onClick = onClick, shape = RectangleShape, contentPadding = PaddingValues(vertical = 8.dp)) { Text(label) }

@Composable
private fun UnfinishedCard(attempt: Attempt, onResume: (String) -> Unit, onDiscard: () -> Unit) = ReadingCard {
    Text(attempt.label(), style = MaterialTheme.typography.titleMedium)
    Text(
        if (attempt.scope == Scope.Full) {
            val end = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(attempt.startedAt + FULL_TEST_MILLIS))
            stringResource(R.string.reading_ends_at, end)
        } else stringResource(R.string.reading_time_used, clock(attempt.usedMillis)),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onResume(attempt.id) }) { Text(stringResource(R.string.reading_resume)) }
        TextButton(onClick = onDiscard) { Text(stringResource(R.string.reading_discard)) }
    }
}

/** [result] is the newest result of the full test, or null when it was never finished. */
@Composable
private fun TestCard(test: ReadingTest, result: Score?, actions: ReadingHomeActions, onDelete: () -> Unit) = ReadingCard {
    var parts by rememberSaveable { mutableStateOf(false) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(test.name(), style = MaterialTheme.typography.titleMedium)
        if (result != null && result.total > 0) Text(result.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    Text(test.passages.map { it.topic() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
    Text(
        pluralStringResource(R.plurals.reading_passages, test.passages.size, test.passages.size) + " · " +
            pluralStringResource(R.plurals.reading_questions, test.questions.size, test.questions.size) + " · " + stringResource(R.string.reading_hour),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { actions.onStart(test.id, Scope.Full) }) {
            Text(stringResource(if (result == null) R.string.reading_full_test else R.string.reading_again))
        }
        Pill(stringResource(R.string.reading_parts), onClick = { parts = !parts }, selected = parts)
    }
    if (parts) Column {
        Text(stringResource(R.string.reading_by_passage), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (passage in test.passages) Pill(passage.title, onClick = { actions.onStart(test.id, Scope.OnePassage(passage.id)) })
        }
        Text(stringResource(R.string.reading_by_type), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((type, questions) in test.questions.groupBy { it.type }.toSortedMap()) {
                Pill("${stringResource(type.labelRes())} · ${questions.size}", onClick = { actions.onStart(test.id, Scope.OneType(type)) })
            }
        }
        val noted = test.passages.filter { it.notes.isNotEmpty() }
        if (noted.isNotEmpty()) {
            Text(stringResource(R.string.reading_notes_title), style = MaterialTheme.typography.labelLarge)
            for (passage in noted) Link(passage.title) { actions.onNotes(test.id, passage.id) }
        }
    }
    if (test.builtInNumber == null) Link(stringResource(R.string.reading_delete_test), onClick = onDelete)
}

/** One submitted attempt, opening its result. Also used for earlier attempts on the result screen. */
@Composable
internal fun FinishedAttempt(attempt: Attempt, score: Score, onResult: (String) -> Unit) = ReadingCard {
    val day = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(attempt.startedAt))
    Text(attempt.label(), style = MaterialTheme.typography.titleMedium)
    Link("${score.label()} · $day") { onResult(attempt.id) }
}
