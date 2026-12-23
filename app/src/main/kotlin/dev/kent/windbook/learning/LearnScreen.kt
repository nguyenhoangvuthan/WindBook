package dev.kent.windbook.learning

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.data.db.VocabularyRow
import dev.kent.windbook.ui.components.EmptyState
import dev.kent.windbook.ui.components.Pill
import dev.kent.windbook.ui.components.ScreenTitle
import dev.kent.windbook.ui.components.TabScreenInsets
import dev.kent.windbook.ui.icons.WindBookIcons
import dev.kent.windbook.ui.theme.PillShape

@Composable
fun LearnRoute(onOpen: (String, String) -> Unit, startWithWords: Boolean, reading: @Composable () -> Unit, grammar: @Composable () -> Unit) {
    val viewModel = hiltViewModel<LearnViewModel>()
    val pronunciation = hiltViewModel<PronunciationViewModel>()
    val words by viewModel.words.collectAsStateWithLifecycle()
    val deletionFailed by viewModel.deletionFailed.collectAsStateWithLifecycle()

    LearnScreen(words, onOpen, viewModel::deleteWord,
        pronounce = { term -> PronunciationAction(term, pronunciation, showHint = false) },
        startWithWords = startWithWords, reading = reading, grammar = grammar)
    PronunciationFeedback(pronunciation)
    if (deletionFailed) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeletionFailure,
            text = { Text(stringResource(R.string.learn_delete_failed)) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissDeletionFailure) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

private enum class LearnSection(@StringRes val label: Int) {
    READING(R.string.reading_segment),
    GRAMMAR(R.string.grammar_segment),
    WORDS(R.string.learn_words_segment),
}

@Composable
internal fun LearnScreen(
    words: List<VocabularyRow>?,
    onOpen: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    pronounce: @Composable (String) -> Unit,
    startWithWords: Boolean = false,
    reading: @Composable () -> Unit = {},
    grammar: @Composable () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf(if (startWithWords) LearnSection.WORDS else LearnSection.READING) }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(TabScreenInsets).imePadding(),
    ) {
        ScreenTitle(stringResource(R.string.learn_title))
        FlowRow(Modifier.padding(horizontal = 16.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (choice in LearnSection.entries) Pill(stringResource(choice.label), onClick = { section = choice }, selected = section == choice)
        }
        when (section) {
            LearnSection.READING -> { reading(); return@Column }
            LearnSection.GRAMMAR -> { grammar(); return@Column }
            LearnSection.WORDS -> Unit
        }
        if (words == null) return@Column
        if (words.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.ai_vocabulary_empty),
                body = stringResource(R.string.learn_empty_body),
            )
            return@Column
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.learn_search)) },
            leadingIcon = { Icon(WindBookIcons.Search, contentDescription = null) },
            singleLine = true,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val search = query.trim()
        val visible = words.filter {
            it.word.term.contains(search, ignoreCase = true) ||
                it.word.meaning.contains(search, ignoreCase = true)
        }
        if (visible.isEmpty()) {
            Text(
                stringResource(R.string.learn_no_matches),
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(visible, key = { it.word.id }) { row ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(row.word.term, style = MaterialTheme.typography.titleMedium)
                            Text(row.word.meaning, style = MaterialTheme.typography.bodyMedium)
                            if (row.quote.isNotBlank() && !row.quote.equals(row.word.term, ignoreCase = true)) {
                                Text(
                                    row.quote,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            FlowRow {
                                pronounce(row.word.term)
                                TextButton(onClick = { onOpen(row.bookId, row.annotationId) }) {
                                    Text(stringResource(R.string.notes_open))
                                }
                                TextButton(onClick = { onDelete(row.word.id) }) {
                                    Text(stringResource(R.string.notes_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
