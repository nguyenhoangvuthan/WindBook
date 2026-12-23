package dev.kent.windbook.learning.reading

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.R
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.Passage
import dev.kent.windbook.core.model.reading.Question
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.core.model.reading.findEvidence
import dev.kent.windbook.core.model.reading.isCorrect
import dev.kent.windbook.core.model.reading.letter
import dev.kent.windbook.core.model.reading.score
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [earlier] are other submitted attempts at the same test and scope, newest first. */
data class ReadingResultState(val attempt: Attempt, val excluded: Set<String>, val earlier: List<Pair<Attempt, Score>>)

@HiltViewModel(assistedFactory = ReadingResultViewModel.Factory::class)
class ReadingResultViewModel @AssistedInject constructor(
    @Assisted private val attemptId: String,
    private val repository: ReadingTestsRepository,
) : ViewModel() {
    /** Null while loading. */
    val state: StateFlow<ReadingResultState?> = combine(repository.attempts, repository.excluded) { attempts, excluded ->
        val attempt = attempts.firstOrNull { it.id == attemptId } ?: return@combine null
        val earlier = attempts.filter {
            it.id != attemptId && it.submittedAt != null && it.startedAt <= attempt.startedAt && it.test.id == attempt.test.id && it.scope == attempt.scope
        }
        ReadingResultState(attempt, excluded.of(attempt.test), earlier.map { it to score(it.questions, it.answers, excluded.of(it.test)) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setExcluded(questionId: String, excluded: Boolean) {
        viewModelScope.launch { repository.attempt(attemptId).first()?.let { repository.setExcluded(it.test, questionId, excluded) } }
    }

    @AssistedFactory interface Factory { fun create(attemptId: String): ReadingResultViewModel }
}

@Composable
fun ReadingResultRoute(attemptId: String, onResult: (String) -> Unit, onBack: () -> Unit) {
    val viewModel = hiltViewModel<ReadingResultViewModel, ReadingResultViewModel.Factory>(
        key = "result:$attemptId", creationCallback = { it.create(attemptId) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    state?.let { ReadingResultScreen(it, viewModel::setExcluded, onResult, onBack) } ?: ReadingPage(stringResource(R.string.reading_result), onBack) {}
}

@Composable
internal fun ReadingResultScreen(
    state: ReadingResultState,
    onExclude: (questionId: String, excluded: Boolean) -> Unit,
    onResult: (attemptId: String) -> Unit,
    onBack: () -> Unit,
) {
    val attempt = state.attempt
    val questions = attempt.questions
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    fun part(questions: List<Question>) = score(questions, attempt.answers, state.excluded)

    val shownQuestion = questions.firstOrNull { it.id == shown }
    if (shownQuestion != null) {
        BackHandler { shown = null }
        EvidencePage(attempt.test.passages.first { shownQuestion in it.questions }, shownQuestion.evidence) { shown = null }
        return
    }
    ReadingPage(stringResource(R.string.reading_result), onBack) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(attempt.label(), style = MaterialTheme.typography.titleMedium) }
            item { Text(part(questions).label(), style = MaterialTheme.typography.headlineMedium) }
            item { Text(stringResource(R.string.reading_time_used, clock(attempt.timeUsed)), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val passages = attempt.test.passages.map { it.title to it.questions.filter(questions::contains) }.filter { it.second.isNotEmpty() }
            if (passages.size > 1) item { ScoreCard(R.string.reading_by_passage, passages.map { it.first to part(it.second) }) }
            val types = questions.groupBy { it.type }.toSortedMap()
            if (types.size > 1) item {
                ScoreCard(R.string.reading_by_type, types.map { stringResource(it.key.labelRes()) to part(it.value) })
            }
            itemsIndexed(questions, key = { _, question -> question.id }) { index, question ->
                QuestionResult(index + 1, question, attempt.answers[question.id], question.id in state.excluded, onExclude) { shown = question.id }
            }
            if (state.earlier.isNotEmpty()) {
                item { SectionHeading(stringResource(R.string.reading_earlier)) }
                items(state.earlier, key = { "earlier-${it.first.id}" }) { (earlier, score) -> FinishedAttempt(earlier, score, onResult) }
            }
        }
    }
}

@Composable
private fun ScoreCard(title: Int, scores: List<Pair<String, Score>>) = ReadingCard {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    for ((name, score) in scores) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f))
        Text(score.label(), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuestionResult(number: Int, question: Question, answer: String?, excluded: Boolean, onExclude: (String, Boolean) -> Unit, onShow: () -> Unit) = ReadingCard {
    val right = isCorrect(question, answer)
    Text(
        stringResource(if (excluded) R.string.reading_not_counted else if (right) R.string.reading_right else R.string.reading_wrong),
        style = MaterialTheme.typography.labelLarge,
        color = if (excluded) MaterialTheme.colorScheme.onSurfaceVariant else if (right) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
    )
    Text("$number. ${question.prompt}", style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.reading_your_answer, answer?.takeIf { it.isNotBlank() }?.let { described(question, it) } ?: stringResource(R.string.reading_no_answer)))
    Text(stringResource(R.string.reading_key, question.answers.joinToString(" / ") { described(question, it) }))
    val vietnamese = LocalConfiguration.current.locales[0].language == "vi"
    Text(if (vietnamese) question.explainVi else question.explainEn, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (question.evidence.isNotBlank()) TextButton(onClick = onShow, modifier = Modifier.testTag("show-${question.id}")) {
            Text(stringResource(R.string.reading_show))
        }
        TextButton(onClick = { onExclude(question.id, !excluded) }, modifier = Modifier.testTag("exclude-${question.id}")) {
            Text(stringResource(if (excluded) R.string.reading_key_undo else R.string.reading_key_wrong))
        }
    }
}

/** A letter together with the option it stands for; every other answer as it is. */
private fun described(question: Question, answer: String): String =
    if (question.type != QuestionType.CHOICE && question.type != QuestionType.HEADING) answer
    else question.options.indices.firstOrNull { letter(it) == answer }?.let { option(it, question.options[it]) } ?: answer

@Composable
private fun EvidencePage(passage: Passage, evidence: String, onBack: () -> Unit) {
    val found = findEvidence(passage, evidence)
    // Item 0 is the title.
    val list = rememberLazyListState(found?.paragraph?.plus(1) ?: 0)
    val mark = SpanStyle(background = MaterialTheme.colorScheme.primaryContainer, color = MaterialTheme.colorScheme.onPrimaryContainer)
    ReadingPage(stringResource(R.string.reading_tab_passage), onBack) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text(passage.title, style = MaterialTheme.typography.headlineSmall) }
            itemsIndexed(passage.paragraphs) { index, text ->
                ParagraphRow(index) {
                    Text(if (index == found?.paragraph) buildAnnotatedString { append(text); addStyle(mark, found.start, found.end) } else AnnotatedString(text), style = PassageStyle)
                }
            }
        }
    }
}
