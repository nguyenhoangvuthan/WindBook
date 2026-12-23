package dev.kent.windbook.backup

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.core.model.backup.RestorePreview
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun backupFileName(now: Long, zone: ZoneId): String =
    "Updraft-backup-" + DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(now).atZone(zone)) + ".zip"

/** Wires the view model to the document pickers; everything visible lives in [BackupSection] and [BackupDialogs]. */
@Composable
fun BackupSectionRoute(viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var includeBooks by rememberSaveable { mutableStateOf(false) }
    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.write(uri, includeBooks)
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspect(uri)
    }
    BackupSection(state, onSave = viewModel::beginSave, onRestore = { opener.launch(arrayOf("application/zip")) })
    BackupDialogs(
        state,
        onSaveChosen = { include ->
            includeBooks = include
            viewModel.dismiss()
            creator.launch(backupFileName(System.currentTimeMillis(), ZoneId.systemDefault()))
        },
        onRestore = viewModel::restore,
        onDismiss = viewModel::dismiss,
    )
}

@Composable
fun BackupSection(state: BackupUiState, onSave: () -> Unit, onRestore: () -> Unit) {
    val idle = state is BackupUiState.Idle
    Column {
        Text(
            stringResource(R.string.backup_hint),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        BackupRow(stringResource(R.string.backup_save), idle, onSave)
        BackupRow(stringResource(R.string.backup_restore), idle, onRestore)
    }
}

@Composable
private fun BackupRow(label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun BackupDialogs(state: BackupUiState, onSaveChosen: (includeBooks: Boolean) -> Unit, onRestore: () -> Unit, onDismiss: () -> Unit) {
    when (state) {
        BackupUiState.Idle -> Unit
        BackupUiState.Estimating -> ProgressDialog(R.string.backup_estimating)
        BackupUiState.Writing -> ProgressDialog(R.string.backup_writing)
        BackupUiState.Inspecting -> ProgressDialog(R.string.backup_inspecting)
        BackupUiState.Restoring -> ProgressDialog(R.string.backup_restoring)
        is BackupUiState.Options -> OptionsDialog(state.booksBytes, onSaveChosen, onDismiss)
        is BackupUiState.Saved -> MessageDialog(
            stringResource(R.string.backup_saved, Formatter.formatShortFileSize(LocalContext.current, state.bytes), state.books, state.files),
            onDismiss,
        )
        is BackupUiState.Preview -> PreviewDialog(state, onRestore, onDismiss)
        is BackupUiState.Restored -> MessageDialog(
            (listOf(stringResource(R.string.backup_restored)) + followUps(state.preview)).joinToString("\n\n"),
            onDismiss,
        )
        is BackupUiState.Error -> MessageDialog(stringResource(state.messageRes), onDismiss)
    }
}

/**
 * What the learner may still need to do after a restore, each count with the action that works for it: imported
 * books are reconnected one by one (or by restoring a backup with their files), folder books by choosing the folder
 * again. Books that received their file are only reported.
 */
@Composable
private fun followUps(preview: RestorePreview): List<String> = buildList {
    if (preview.filesAttached > 0) add(stringResource(R.string.backup_preview_files_attached, preview.filesAttached))
    if (preview.needReconnect > 0) {
        add(stringResource(R.string.backup_preview_reconnect, preview.needReconnect) + "\n" + stringResource(R.string.backup_reconnect_hint))
    }
    if (preview.folderBooksToReconnect > 0) {
        add(stringResource(R.string.backup_preview_folder_books, preview.folderBooksToReconnect) + "\n" + stringResource(R.string.backup_folder_hint))
    }
}

/** No buttons and no dismissal: the learner must see that the work is in progress. */
@Composable
private fun ProgressDialog(messageRes: Int) {
    AlertDialog(
        onDismissRequest = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(28.dp))
                Spacer(Modifier.width(16.dp))
                Text(stringResource(messageRes))
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun MessageDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun OptionsDialog(booksBytes: Long, onSaveChosen: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var includeBooks by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(includeBooks, role = Role.Checkbox) { includeBooks = it }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = includeBooks, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.backup_include_books, Formatter.formatShortFileSize(LocalContext.current, booksBytes)))
                }
                Text(
                    stringResource(if (includeBooks) R.string.backup_with_books else R.string.backup_data_only),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSaveChosen(includeBooks) }) { Text(stringResource(R.string.backup_choose_location)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PreviewDialog(state: BackupUiState.Preview, onRestore: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_preview_title)) },
        text = { PreviewContent(state.preview, state.alreadyRestored) },
        confirmButton = {
            if (state.alreadyRestored) TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            else TextButton(onClick = onRestore) { Text(stringResource(R.string.backup_restore_confirm)) }
        },
        dismissButton = if (state.alreadyRestored) null else ({ TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }),
    )
}

@Composable
private fun PreviewContent(preview: RestorePreview, alreadyRestored: Boolean) {
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (alreadyRestored) {
            Text(stringResource(R.string.backup_preview_already), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        } else {
            Text(stringResource(R.string.backup_preview_note), style = MaterialTheme.typography.bodyMedium)
        }
        val body = MaterialTheme.typography.bodyLarge
        Text(stringResource(R.string.backup_preview_new_books, preview.newBooks), style = body)
        Text(stringResource(R.string.backup_preview_reused_books, preview.reusedBooks), style = body)
        Text(stringResource(R.string.backup_preview_notes, preview.notes), style = body)
        Text(stringResource(R.string.backup_preview_bookmarks, preview.bookmarks), style = body)
        Text(stringResource(R.string.backup_preview_words, preview.words), style = body)
        if (preview.readingTests + preview.readingResults > 0) {
            Text(stringResource(R.string.backup_preview_reading, preview.readingTests, preview.readingResults), style = body)
        }
        if (preview.renamed > 0) Text(stringResource(R.string.backup_preview_renamed, preview.renamed), style = body)
        if (preview.keptLocal > 0) Text(stringResource(R.string.backup_preview_kept_local, preview.keptLocal), style = body)
        if (preview.filesAttached > 0) Text(stringResource(R.string.backup_preview_files_attached, preview.filesAttached), style = body)
        if (preview.needReconnect > 0) {
            Text(stringResource(R.string.backup_preview_reconnect, preview.needReconnect), style = body)
            Text(stringResource(R.string.backup_reconnect_hint), style = MaterialTheme.typography.bodyMedium)
        }
        if (preview.folderBooksToReconnect > 0) {
            Text(stringResource(R.string.backup_preview_folder_books, preview.folderBooksToReconnect), style = body)
            Text(stringResource(R.string.backup_folder_hint), style = MaterialTheme.typography.bodyMedium)
        }
        if (preview.possibleDuplicates.isNotEmpty()) {
            Text(stringResource(R.string.backup_preview_duplicates), style = body, modifier = Modifier.padding(top = 8.dp))
            preview.possibleDuplicates.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
