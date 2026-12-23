package dev.kent.windbook.learning.reading

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import dev.kent.windbook.core.model.reading.NoteKind
import dev.kent.windbook.core.model.reading.Passage
import dev.kent.windbook.learning.PronunciationAction
import dev.kent.windbook.learning.PronunciationFeedback
import dev.kent.windbook.learning.PronunciationViewModel

@Composable
fun ReadingNotesRoute(testId: String, passageId: String, onBack: () -> Unit) {
    val state by hiltViewModel<ReadingViewModel>().state.collectAsStateWithLifecycle()
    val pronunciation = hiltViewModel<PronunciationViewModel>()
    val passage = state.tests?.firstOrNull { it.id == testId }?.passages?.firstOrNull { it.id == passageId }
    if (passage == null) ReadingPage("", onBack) {}
    else ReadingNotesScreen(passage, onBack) { PronunciationAction(it, pronunciation, showHint = false) }
    PronunciationFeedback(pronunciation)
}

/** Words, phrases and grammar of one passage. A grammar pattern is not something to say aloud, so it has no button. */
@Composable
internal fun ReadingNotesScreen(passage: Passage, onBack: () -> Unit, pronounce: @Composable (String) -> Unit) = ReadingPage(passage.title, onBack) {
    if (passage.notes.isEmpty()) {
        Text(stringResource(R.string.reading_notes_none), Modifier.padding(16.dp))
        return@ReadingPage
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (kind in NoteKind.entries) {
            val notes = passage.notes.filter { it.kind == kind }
            if (notes.isEmpty()) continue
            item {
                SectionHeading(stringResource(when (kind) {
                    NoteKind.WORD -> R.string.reading_notes_words
                    NoteKind.PHRASE -> R.string.reading_notes_phrases
                    NoteKind.GRAMMAR -> R.string.reading_notes_grammar
                }))
            }
            items(notes) { note ->
                ReadingCard {
                    Text(note.text, style = MaterialTheme.typography.titleMedium)
                    Text(note.meaningVi)
                    if (note.sentence.isNotBlank()) Text(note.sentence, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (kind != NoteKind.GRAMMAR) pronounce(note.text)
                }
            }
        }
    }
}
