package dev.kent.windbook.learning.grammar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.model.grammar.Bilingual
import dev.kent.windbook.core.model.grammar.GrammarLevel
import dev.kent.windbook.core.model.grammar.Lesson
import dev.kent.windbook.core.model.grammar.LessonStatus
import dev.kent.windbook.core.model.grammar.nextLesson
import dev.kent.windbook.learning.reading.ReadingCard
import dev.kent.windbook.learning.reading.SectionHeading
import dev.kent.windbook.ui.icons.WindBookIcons

internal const val GRAMMAR_HOME_TAG = "grammar-home"

internal val inVietnamese: Boolean @Composable get() = LocalConfiguration.current.locales[0].language == "vi"
internal val Bilingual.shown: String @Composable get() = if (inVietnamese) vi else en

/** IELTS publishes no grammar list per band, so the app calls these approximate. */
private val GrammarLevel.band: String
    get() = when (this) {
        GrammarLevel.B1 -> "4.0–5.0"
        GrammarLevel.B2 -> "5.5–6.5"
        GrammarLevel.C1 -> "7.0–8.0"
    }

@Composable
fun GrammarHomeRoute(onLesson: (String) -> Unit, viewModel: GrammarViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    GrammarHome(state, onLesson)
}

@Composable
internal fun GrammarHome(state: GrammarState, onLesson: (String) -> Unit) {
    val lessons = state.lessons ?: return
    LazyColumn(
        Modifier.fillMaxSize().testTag(GRAMMAR_HOME_TAG), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        nextLesson(lessons, state::status)?.let { next -> item(key = "next") { NextCard(next, state.status(next.id), onLesson) } }
        for ((level, group) in lessons.groupBy { it.level }) {
            item(key = level) {
                FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) {
                    SectionHeading(stringResource(R.string.grammar_level, level.name, level.band))
                    Text(
                        stringResource(R.string.grammar_count, group.count { state.status(it.id) != LessonStatus.NEW }, group.size),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(group, key = { it.id }) { LessonCard(it, state.status(it.id)) { onLesson(it.id) } }
        }
    }
}

/** The title in the language of the app, with the English name below a Vietnamese one. */
@Composable
private fun LessonTitle(lesson: Lesson, modifier: Modifier = Modifier) = Column(modifier) {
    Text(lesson.title.shown, style = MaterialTheme.typography.titleMedium)
    if (inVietnamese) Text(lesson.title.en, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NextCard(lesson: Lesson, status: LessonStatus, onLesson: (String) -> Unit) = ReadingCard {
    Text(
        stringResource(if (status == LessonStatus.REVIEW_DUE) R.string.grammar_due else R.string.grammar_continue),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        LessonTitle(lesson, Modifier.weight(1f))
        Button(onClick = { onLesson(lesson.id) }) { Text(stringResource(R.string.grammar_open)) }
    }
}

@Composable
private fun LessonCard(lesson: Lesson, status: LessonStatus, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.heightIn(min = 56.dp).padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            LessonTitle(lesson, Modifier.weight(1f))
            val label = when (status) {
                LessonStatus.NEW -> return@Row
                LessonStatus.LEARNED -> R.string.grammar_learned
                LessonStatus.REVIEW_DUE -> R.string.grammar_due
                LessonStatus.REVIEWED -> R.string.grammar_reviewed
            }
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (status != LessonStatus.REVIEW_DUE) {
                Icon(WindBookIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
    }
