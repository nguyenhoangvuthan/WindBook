package dev.kent.windbook.learning.reading

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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
import dev.kent.windbook.core.data.reading.ImportOutcome
import dev.kent.windbook.core.data.reading.Reason
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.FULL_TEST_MILLIS
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.ui.components.Pill
import java.text.DateFormat
import java.util.Date

internal const val READING_HOME_TAG = "reading-home"

data class ReadingHomeActions(
    val onAdd: () -> Unit,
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
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    // Many file managers report a copied JSON file as plain text or binary data, so every file can be chosen.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::import) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(viewModel) { viewModel.opened.collect(onAttempt) }
    ReadingHome(state, ReadingHomeActions(
        onAdd = { picker.launch(arrayOf("*/*")) }, onLesson = onLesson, onNotes = onNotes, onStart = viewModel::start,
        onResume = onAttempt, onDiscard = viewModel::discard, onResult = onResult, onDeleteTest = viewModel::deleteTest,
    ))
    outcome?.let { ImportOutcomeDialog(it, viewModel::dismissOutcome) }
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
        item { SectionHeading(stringResource(R.string.reading_learning)) }
        item {
            ReadingCard {
                Text(stringResource(R.string.reading_types_title), style = MaterialTheme.typography.titleMedium)
                for (type in QuestionType.entries) Link(stringResource(type.labelRes())) { actions.onLesson(type) }
            }
        }
        val noted = state.tests.orEmpty().flatMap { test -> test.passages.filter { it.notes.isNotEmpty() }.map { test.id to it } }
        if (noted.isNotEmpty()) item {
            ReadingCard {
                Text(stringResource(R.string.reading_notes_title), style = MaterialTheme.typography.titleMedium)
                for ((testId, passage) in noted) Link(passage.title, passage.source) { actions.onNotes(testId, passage.id) }
            }
        }
        item { SectionHeading(stringResource(R.string.reading_exam)) }
        if (state.unfinished.isNotEmpty()) {
            item { Text(stringResource(R.string.reading_unfinished), style = MaterialTheme.typography.titleMedium) }
            items(state.unfinished, key = { "unfinished-${it.id}" }) { UnfinishedCard(it, actions.onResume) { discarding = it.id } }
        }
        if (state.tests?.isEmpty() == true) item {
            Text(stringResource(R.string.reading_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(state.tests.orEmpty(), key = { "test-${it.id}" }) { TestCard(it, actions.onStart) { deleting = it.id } }
        if (state.tests != null) item { Button(onClick = actions.onAdd) { Text(stringResource(R.string.reading_add)) } }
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
private fun Link(label: String, detail: String? = null, onClick: () -> Unit) =
    // Without side padding the usual round button shape would cut off the corners of a long text.
    TextButton(onClick = onClick, shape = RectangleShape, contentPadding = PaddingValues(vertical = 8.dp)) {
        Column {
            Text(label)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }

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

@Composable
private fun TestCard(test: ReadingTest, onStart: (String, Scope) -> Unit, onDelete: () -> Unit) = ReadingCard {
    var exercises by rememberSaveable { mutableStateOf(false) }
    Text(test.title, style = MaterialTheme.typography.titleMedium)
    Text(
        pluralStringResource(R.plurals.reading_passages, test.passages.size, test.passages.size) + " · " +
            pluralStringResource(R.plurals.reading_questions, test.questions.size, test.questions.size) + " · " + stringResource(R.string.reading_hour),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onStart(test.id, Scope.Full) }) { Text(stringResource(R.string.reading_full_test)) }
        Pill(stringResource(R.string.reading_exercises), onClick = { exercises = !exercises }, selected = exercises)
    }
    if (exercises) Column {
        Text(stringResource(R.string.reading_by_passage), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (passage in test.passages) Pill(passage.title, onClick = { onStart(test.id, Scope.OnePassage(passage.id)) })
        }
        Text(stringResource(R.string.reading_by_type), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((type, questions) in test.questions.groupBy { it.type }.toSortedMap()) {
                Pill("${stringResource(type.labelRes())} · ${questions.size}", onClick = { onStart(test.id, Scope.OneType(type)) })
            }
        }
    }
    Link(stringResource(R.string.reading_delete_test), onClick = onDelete)
}

/** One submitted attempt, opening its result. Also used for earlier attempts on the result screen. */
@Composable
internal fun FinishedAttempt(attempt: Attempt, score: Score, onResult: (String) -> Unit) = ReadingCard {
    val day = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(attempt.startedAt))
    Text(attempt.label(), style = MaterialTheme.typography.titleMedium)
    Link("${score.label()} · $day") { onResult(attempt.id) }
}

@Composable
internal fun ImportOutcomeDialog(outcome: ImportOutcome, onDismiss: () -> Unit) {
    val message = when (outcome) {
        is ImportOutcome.Added -> stringResource(R.string.reading_added, outcome.tests, outcome.updated, outcome.unchanged)
        is ImportOutcome.Rejected -> stringResource(when (outcome.reason) {
            Reason.NOT_A_TEST_FILE -> R.string.reading_not_a_file
            Reason.NEWER_FORMAT -> R.string.reading_newer_file
            Reason.DAMAGED -> R.string.reading_damaged_file
            Reason.TOO_LARGE -> R.string.reading_too_large_file
        })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
