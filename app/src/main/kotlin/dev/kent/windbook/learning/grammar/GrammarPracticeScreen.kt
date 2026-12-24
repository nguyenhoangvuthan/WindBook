package dev.kent.windbook.learning.grammar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.model.grammar.Exercise
import dev.kent.windbook.core.model.grammar.ExerciseKind
import dev.kent.windbook.core.model.grammar.Lesson
import dev.kent.windbook.core.model.grammar.LessonStatus
import dev.kent.windbook.core.model.grammar.isPassed
import dev.kent.windbook.core.model.grammar.isRight
import dev.kent.windbook.core.model.grammar.sentenceWith
import dev.kent.windbook.learning.reading.PassageStyle
import dev.kent.windbook.learning.reading.ReadingCard
import dev.kent.windbook.learning.reading.ReadingPage
import dev.kent.windbook.learning.reading.SectionHeading
import kotlin.random.Random

internal const val GRAMMAR_PRACTICE_TAG = "grammar-practice"

private const val RIGHT = 'r'
private const val COUNTED = 'c'
private const val MISSED = 'm'

@Composable
fun GrammarPracticeRoute(lessonId: String, onDone: () -> Unit, onBack: () -> Unit) {
    val viewModel = hiltViewModel<GrammarViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notSaved by viewModel.notSaved.collectAsStateWithLifecycle()
    val lesson = state.lessons?.firstOrNull { it.id == lessonId }
    if (lesson == null) ReadingPage("", onBack) {}
    else GrammarPracticeScreen(lesson, state.status(lessonId), notSaved, onPassed = { viewModel.passed(lessonId) }, onDone, onBack)
}

/** One exercise at a time, each explained at once, then the result. [onPassed] is called when enough answers were right. */
@Composable
internal fun GrammarPracticeScreen(lesson: Lesson, status: LessonStatus, notSaved: Boolean, onPassed: () -> Unit, onDone: () -> Unit, onBack: () -> Unit) {
    var seed by rememberSaveable { mutableLongStateOf(Random.nextLong()) }
    /** One mark for every exercise that was checked. */
    var marks by rememberSaveable { mutableStateOf("") }
    var checked by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    /** This run is already in the progress. The result can come back days later, when a new pass would count as the review. */
    var recorded by rememberSaveable { mutableStateOf(false) }
    var showRule by rememberSaveable { mutableStateOf(false) }
    val index = if (checked) marks.length - 1 else marks.length

    if (showRule) {
        BackHandler { showRule = false }
        ReadingPage(lesson.title.shown, onBack = { showRule = false }) {
            LessonText(lesson)
            TextButton(onClick = { showRule = false }, Modifier.fillMaxWidth().padding(16.dp).testTag("back-to-exercise")) { Text(stringResource(R.string.back)) }
        }
        return
    }
    if (index == lesson.exercises.size) {
        LaunchedEffect(status) { if (status == LessonStatus.LEARNED || status == LessonStatus.REVIEWED) recorded = true }
        GrammarResult(lesson, marks, status, notSaved, onPassed = { if (!recorded) onPassed() }, onDone, onBack, onAgain = { marks = ""; recorded = false; seed = Random.nextLong() })
        return
    }
    val exercise = lesson.exercises[index]
    val focus = LocalFocusManager.current
    fun check() {
        if (checked || typed.isBlank()) return
        marks += if (isRight(exercise, typed)) RIGHT else MISSED
        checked = true
        focus.clearFocus() // The keyboard would hide the explanation.
    }
    ReadingPage("${index + 1}/${lesson.exercises.size}", onBack) {
        val list = rememberLazyListState()
        LaunchedEffect(index) { list.scrollToItem(0) }
        LazyColumn(Modifier.weight(1f).testTag(GRAMMAR_PRACTICE_TAG), list, PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(lesson.title.shown, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item { Task(exercise) }
            item {
                if (exercise.kind == ExerciseKind.CHOICE) {
                    val options = remember(seed, index) { exercise.options.shuffled(Random(seed + index)) }
                    Options(options, typed, enabled = !checked) { typed = it }
                } else OutlinedTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth(), readOnly = checked, label = { Text(stringResource(R.string.reading_answer)) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done), // Spelling is part of the answer.
                    keyboardActions = KeyboardActions(onDone = { check() }), singleLine = true,
                )
            }
            if (checked) {
                item { Verdict(exercise, marks.last()) }
                item {
                    Column {
                        if (marks.last() == MISSED && exercise.kind != ExerciseKind.CHOICE) TextButton(onClick = { marks = marks.dropLast(1) + COUNTED }) {
                            Text(stringResource(R.string.grammar_also_fits))
                        }
                        TextButton(onClick = { showRule = true }) { Text(stringResource(R.string.grammar_rule_again)) }
                    }
                }
            }
        }
        if (checked) BottomButton(stringResource(if (index == lesson.exercises.lastIndex) R.string.grammar_see_result else R.string.grammar_next)) {
            checked = false
            typed = ""
        } else BottomButton(stringResource(R.string.grammar_check), enabled = typed.isNotBlank(), onClick = ::check)
    }
}

@Composable
private fun Task(exercise: Exercise) = ReadingCard {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        stringResource(when (exercise.kind) {
            ExerciseKind.CHOICE -> R.string.grammar_do_choice
            ExerciseKind.GAP -> R.string.grammar_do_gap
            ExerciseKind.CORRECT -> R.string.grammar_do_correct
        }),
        style = MaterialTheme.typography.labelLarge, color = quiet,
    )
    val mark = SpanStyle(color = MaterialTheme.colorScheme.error, textDecoration = TextDecoration.Underline)
    Text(
        buildAnnotatedString {
            append(exercise.prompt)
            if (exercise.kind == ExerciseKind.CORRECT) exercise.prompt.indexOf(exercise.wrong).let { addStyle(mark, it, it + exercise.wrong.length) }
        },
        Modifier.padding(vertical = 8.dp), style = PassageStyle,
    )
    when (exercise.kind) {
        ExerciseKind.CHOICE -> Unit
        ExerciseKind.GAP -> Text(stringResource(R.string.grammar_use, exercise.hint), style = MaterialTheme.typography.bodyMedium, color = quiet)
        ExerciseKind.CORRECT -> Text(stringResource(R.string.grammar_replace, exercise.wrong), style = MaterialTheme.typography.bodyMedium, color = quiet)
    }
}

@Composable
private fun Options(options: List<String>, chosen: String, enabled: Boolean, onChoose: (String) -> Unit) = Column(Modifier.selectableGroup()) {
    for (option in options) Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(chosen == option, enabled, Role.RadioButton) { onChoose(option) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = chosen == option, onClick = null, Modifier.padding(end = 12.dp), enabled)
        Text(option, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Verdict(exercise: Exercise, mark: Char) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
        stringResource(when (mark) {
            RIGHT -> R.string.reading_right
            COUNTED -> R.string.grammar_counted
            else -> R.string.grammar_miss
        }),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleMedium, color = if (mark == MISSED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
    if (mark != RIGHT) Text(stringResource(R.string.reading_lesson_answer, exercise.answers.joinToString(" / ")), style = MaterialTheme.typography.bodyLarge)
    Text(exercise.explain.shown)
    if (inVietnamese) Text(
        exercise.explain.en, style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic), color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun GrammarResult(
    lesson: Lesson, marks: String, status: LessonStatus, notSaved: Boolean,
    onPassed: () -> Unit, onDone: () -> Unit, onBack: () -> Unit, onAgain: () -> Unit,
) {
    val right = marks.count { it != MISSED }
    val passed = isPassed(right, marks.length)
    LaunchedEffect(Unit) { if (passed) onPassed() }
    ReadingPage(stringResource(R.string.reading_result), onBack) {
        LazyColumn(Modifier.weight(1f).testTag(GRAMMAR_PRACTICE_TAG), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(lesson.title.shown, style = MaterialTheme.typography.titleMedium) }
            item { Text(stringResource(R.string.reading_score, right, marks.length), style = MaterialTheme.typography.headlineMedium) }
            val message = when {
                !passed -> R.string.grammar_not_passed
                notSaved -> R.string.grammar_not_saved
                status == LessonStatus.LEARNED -> R.string.grammar_learned_now
                status == LessonStatus.REVIEWED -> R.string.grammar_reviewed_now
                else -> null // Not stored yet.
            }
            message?.let { item { Text(stringResource(it)) } }
            val missed = lesson.exercises.filterIndexed { index, _ -> marks[index] == MISSED }
            if (missed.isNotEmpty()) item { SectionHeading(stringResource(R.string.grammar_missed)) }
            itemsIndexed(missed) { _, exercise ->
                ReadingCard {
                    if (exercise.kind == ExerciseKind.CHOICE) Text(exercise.prompt, style = PassageStyle)
                    Text(if (exercise.kind == ExerciseKind.CHOICE) exercise.answers.single() else sentenceWith(exercise, exercise.answers.first()), style = PassageStyle)
                    Text(exercise.explain.shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { TextButton(onClick = onAgain) { Text(stringResource(R.string.grammar_again)) } }
        }
        BottomButton(stringResource(R.string.grammar_done), onClick = onDone)
    }
}
