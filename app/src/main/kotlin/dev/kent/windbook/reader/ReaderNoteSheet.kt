package dev.kent.windbook.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kent.windbook.R
import dev.kent.windbook.ui.theme.Literata

/** A note of the book, read without leaving the page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderNoteSheet(note: ReaderNote, onDismiss: () -> Unit, onGo: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpeningSheetState()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(
                stringResource(R.string.reader_note, note.label).trim(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
            )
            // The way to the note stays reachable below a long note.
            Text(
                note.text,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Literata),
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            )
            TextButton(onClick = onGo, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.reader_note_go)) }
        }
    }
}
