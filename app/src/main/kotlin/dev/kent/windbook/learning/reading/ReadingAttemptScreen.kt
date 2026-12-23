package dev.kent.windbook.learning.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.model.reading.Passage
import dev.kent.windbook.core.model.reading.Question
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.STATEMENT_ANSWERS
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.letter
import dev.kent.windbook.ui.components.Pill
import dev.kent.windbook.ui.theme.Literata

@Composable
fun ReadingAttemptRoute(attemptId: String, onBack: () -> Unit, onFinished: () -> Unit) {
    val viewModel = hiltViewModel<ReadingAttemptViewModel, ReadingAttemptViewModel.Factory>(
        key = "attempt:$attemptId", creationCallback = { it.create(attemptId) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { viewModel.onHidden() }
    }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(state) {
        if (state == ReadingAttemptState.Finished) onFinished()
        if (state == ReadingAttemptState.Missing) onBack()
    }
    (state as? ReadingAttemptState.Open)?.let { ReadingAttemptScreen(it, viewModel::answer, viewModel::submit, onBack) }
        ?: ReadingPage("", onBack) {}
}

@Composable
internal fun ReadingAttemptScreen(
    state: ReadingAttemptState.Open,
    onAnswer: (questionId: String, value: String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    val attempt = state.attempt
    val questions = attempt.questions
    val numbers = questions.withIndex().associate { (index, question) -> question.id to index + 1 }
    val passages = attempt.test.passages.filter { passage -> passage.questions.any { it.id in numbers } }
    var current by rememberSaveable { mutableIntStateOf(0) }
    var answering by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val empty = questions.count { state.answers[it.id].isNullOrBlank() }
    val passage = passages[current.coerceAtMost(passages.lastIndex)]
    val asked = passage.questions.filter { it.id in numbers }

    ReadingPage(stringResource(R.string.reading_passage_number, passages.indexOf(passage) + 1, passages.size), onBack, actions = {
        val time = clock(state.millis)
        val spoken = stringResource(if (attempt.scope == Scope.Full) R.string.reading_time_left else R.string.reading_time_used, time)
        Text(time, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { contentDescription = spoken })
        TextButton(onClick = { if (empty > 0) asking = true else onSubmit() }) { Text(stringResource(R.string.reading_submit)) }
    }) {
        if (passages.size > 1) Row(Modifier.padding(horizontal = 16.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) {
            passages.forEachIndexed { index, _ ->
                val name = stringResource(R.string.reading_passage_number, index + 1, passages.size)
                Pill("${index + 1}", onClick = { current = index }, selected = passages[index] == passage,
                    modifier = Modifier.semantics { contentDescription = name })
            }
        }
        FlowRow(Modifier.padding(horizontal = 16.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(R.string.reading_tab_passage), onClick = { answering = false }, selected = !answering)
            Pill(stringResource(R.string.reading_tab_questions, asked.count { !state.answers[it.id].isNullOrBlank() }, asked.size),
                onClick = { answering = true }, selected = answering)
        }
        if (state.notSaved) Text(
            stringResource(R.string.reading_not_saved), color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        rememberSaveableStateHolder().SaveableStateProvider("${passage.id}/$answering") {
            if (answering) QuestionList(asked, numbers, state.answers, onAnswer) else PassageText(passage)
        }
    }
    if (asking) AskDialog(
        pluralStringResource(R.plurals.reading_submit_empty, empty, empty),
        stringResource(R.string.reading_submit), stringResource(R.string.reading_keep_answering),
        onConfirm = { asking = false; onSubmit() }, onDismiss = { asking = false },
    )
}

@Composable
private fun PassageText(passage: Passage) = LazyColumn(
    Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    item { Text(passage.title, style = MaterialTheme.typography.headlineSmall) }
    itemsIndexed(passage.paragraphs) { index, text -> ParagraphRow(index) { Text(text, style = PassageStyle) } }
}

internal val PassageStyle
    @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontFamily = Literata, lineHeight = MaterialTheme.typography.bodyLarge.fontSize * 1.6f)

/** A paragraph with its letter, which the matching headings questions refer to. */
@Composable
internal fun ParagraphRow(index: Int, content: @Composable () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(letter(index), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    content()
}

@Composable
private fun QuestionList(questions: List<Question>, numbers: Map<String, Int>, answers: Map<String, String>, onAnswer: (String, String) -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for ((type, group) in questions.groupBy { it.type }) {
            item(key = "do-$type") { Instruction(type, group.first().options) }
            items(group, key = { it.id }) { question ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${numbers[question.id]}. ${question.prompt}", style = MaterialTheme.typography.bodyLarge)
                    AnswerInput(question, answers[question.id].orEmpty()) { onAnswer(question.id, it) }
                }
            }
        }
    }

@Composable
private fun Instruction(type: QuestionType, headings: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(stringResource(type.labelRes()), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(when (type) {
            QuestionType.TFNG -> R.string.reading_do_tfng
            QuestionType.CHOICE -> R.string.reading_do_choice
            QuestionType.COMPLETION -> R.string.reading_do_completion
            QuestionType.HEADING -> R.string.reading_do_heading
        }),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (type == QuestionType.HEADING) ReadingCard { headings.forEachIndexed { index, text -> Text(option(index, text), Modifier.padding(vertical = 4.dp)) } }
}

internal fun option(index: Int, text: String) = "${letter(index)}. $text"

@Composable
private fun AnswerInput(question: Question, answer: String, onAnswer: (String) -> Unit) = when (question.type) {
    QuestionType.TFNG -> FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (value in STATEMENT_ANSWERS) Pill(value, onClick = { onAnswer(value) }, selected = answer == value)
    }
    QuestionType.CHOICE -> Column(Modifier.selectableGroup()) {
        question.options.forEachIndexed { index, text ->
            val value = letter(index)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(selected = answer == value, role = Role.RadioButton, onClick = { onAnswer(value) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = answer == value, onClick = null, modifier = Modifier.padding(end = 12.dp))
                Text(option(index, text), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    QuestionType.HEADING -> FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        question.options.forEachIndexed { index, text ->
            val value = letter(index)
            Pill(value, onClick = { onAnswer(value) }, selected = answer == value, modifier = Modifier.semantics { contentDescription = option(index, text) })
        }
    }
    QuestionType.COMPLETION -> {
        // Kept here as well, because the cursor jumps when typed text comes back from outside.
        var typed by rememberSaveable { mutableStateOf(answer) }
        OutlinedTextField(
            typed, { typed = it; onAnswer(it) }, label = { Text(stringResource(R.string.reading_answer)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), // Spelling is part of the answer.
        )
    }
}
