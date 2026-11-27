package dev.kent.windbook.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.R
import dev.kent.windbook.core.data.backup.ArchiveProblem
import dev.kent.windbook.core.data.backup.BackupRepository
import dev.kent.windbook.core.data.backup.BackupResult
import dev.kent.windbook.core.data.backup.InspectResult
import dev.kent.windbook.core.data.backup.RestoreResult
import dev.kent.windbook.core.model.backup.RestorePreview
import dev.kent.windbook.settings.AppInfo
import dev.kent.windbook.settings.AppLanguage
import dev.kent.windbook.settings.AppLocaleController
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the Settings backup section shows. [Options] holds the estimated size of a backup that includes book files. */
sealed interface BackupUiState {
    data object Idle : BackupUiState
    data object Estimating : BackupUiState
    data class Options(val booksBytes: Long) : BackupUiState
    data object Writing : BackupUiState
    data class Saved(val bytes: Long, val books: Int, val files: Int) : BackupUiState
    data object Inspecting : BackupUiState
    data class Preview(val preview: RestorePreview, val alreadyRestored: Boolean) : BackupUiState
    data object Restoring : BackupUiState
    data class Restored(val preview: RestorePreview) : BackupUiState
    data class Error(@StringRes val messageRes: Int) : BackupUiState
}

/** The repository calls the view model needs, so tests can supply a fake. */
interface BackupService {
    suspend fun estimate(includeBooks: Boolean): Long
    suspend fun write(out: OutputStream, includeBooks: Boolean, appVersion: String, languageTag: String?): BackupResult
    suspend fun inspect(input: InputStream): InspectResult
    suspend fun restore(ready: InspectResult.Ready): RestoreResult
    fun discard(ready: InspectResult.Ready)
}

class RepositoryBackupService(private val repository: BackupRepository) : BackupService {
    override suspend fun estimate(includeBooks: Boolean) = repository.estimate(includeBooks)
    override suspend fun write(out: OutputStream, includeBooks: Boolean, appVersion: String, languageTag: String?) =
        repository.write(out, includeBooks, appVersion, languageTag)
    override suspend fun inspect(input: InputStream) = repository.inspect(input)
    override suspend fun restore(ready: InspectResult.Ready) = repository.restore(ready)
    override fun discard(ready: InspectResult.Ready) = repository.discard(ready)
}

/** Opens and deletes the documents the learner picked. Blocking calls; the view model runs them off the main thread. */
interface BackupDocuments {
    fun openOutput(uri: Uri): OutputStream?
    fun openInput(uri: Uri): InputStream?
    fun delete(uri: Uri)
}

class ResolverBackupDocuments(private val resolver: ContentResolver) : BackupDocuments {
    override fun openOutput(uri: Uri): OutputStream? = resolver.openOutputStream(uri, "wt")
    override fun openInput(uri: Uri): InputStream? = resolver.openInputStream(uri)
    override fun delete(uri: Uri) {
        try { DocumentsContract.deleteDocument(resolver, uri) } catch (_: Exception) {}
    }
}

@StringRes
fun ArchiveProblem.messageRes(): Int = when (this) {
    ArchiveProblem.NOT_A_BACKUP -> R.string.backup_problem_not_a_backup
    ArchiveProblem.FUTURE_VERSION -> R.string.backup_problem_future_version
    ArchiveProblem.CORRUPT -> R.string.backup_problem_corrupt
    ArchiveProblem.UNSAFE_ENTRY -> R.string.backup_problem_unsafe
    ArchiveProblem.TOO_LARGE -> R.string.backup_problem_too_large
    ArchiveProblem.NOT_ENOUGH_SPACE -> R.string.backup_problem_no_space
    ArchiveProblem.HASH_MISMATCH -> R.string.backup_problem_hash
}

/**
 * Long work runs in [viewModelScope] so rotation cannot cancel a write or restore half way. A failed or cancelled
 * write deletes the document it created, so a Saved state is never shown for a partial file.
 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val service: BackupService,
    private val documents: BackupDocuments,
    private val locales: AppLocaleController,
    private val appInfo: AppInfo,
) : ViewModel() {
    private val _state = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /** The inspected archive behind a [BackupUiState.Preview]; its scratch directory must be restored or discarded. */
    private var ready: InspectResult.Ready? = null

    private fun busy() = _state.value.let {
        it is BackupUiState.Estimating || it is BackupUiState.Writing || it is BackupUiState.Inspecting || it is BackupUiState.Restoring
    }

    /** "Save backup": estimates the size of a backup with book files, then shows the options. */
    fun beginSave() {
        if (busy()) return
        _state.value = BackupUiState.Estimating
        viewModelScope.launch {
            _state.value = try {
                BackupUiState.Options(service.estimate(includeBooks = true))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupUiState.Error(R.string.backup_error_generic)
            }
        }
    }

    /** Writes the backup into the document the learner just created at [uri]. */
    fun write(uri: Uri, includeBooks: Boolean) {
        if (busy()) return
        _state.value = BackupUiState.Writing
        viewModelScope.launch {
            var failed = false
            try {
                val result = withContext(Dispatchers.IO) {
                    val out = documents.openOutput(uri) ?: error("no stream")
                    out.use { service.write(it, includeBooks, appInfo.versionName, locales.current().tag.ifEmpty { null }) }
                }
                when (result) {
                    is BackupResult.Saved -> _state.value = BackupUiState.Saved(result.bytes, result.books, result.includedBookFiles)
                    is BackupResult.Failed -> failed = true
                }
            } catch (e: CancellationException) {
                discardDocument(uri)
                throw e
            } catch (_: Exception) {
                failed = true
            }
            if (failed) {
                discardDocument(uri)
                _state.value = BackupUiState.Error(R.string.backup_error_write)
            }
        }
    }

    private suspend fun discardDocument(uri: Uri) = withContext(NonCancellable + Dispatchers.IO) { documents.delete(uri) }

    /** Reads the chosen backup into scratch space and shows what restoring it would do. */
    fun inspect(uri: Uri) {
        if (busy()) return
        _state.value = BackupUiState.Inspecting
        viewModelScope.launch {
            _state.value = try {
                val result = withContext(Dispatchers.IO) {
                    val input = documents.openInput(uri) ?: error("no stream")
                    input.use { service.inspect(it) }
                }
                when (result) {
                    is InspectResult.Ready -> {
                        ready = result
                        BackupUiState.Preview(result.preview, result.alreadyRestored)
                    }
                    is InspectResult.Invalid -> BackupUiState.Error(result.problem.messageRes())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupUiState.Error(R.string.backup_problem_corrupt)
            }
        }
    }

    /** Restores the previewed archive. An already restored archive offers no restore, so this does nothing for it. */
    fun restore() {
        val archive = ready ?: return
        if (busy() || archive.alreadyRestored) return
        // Taken before launching: the coordinator owns the scratch from here on and deletes it whatever happens, so
        // onCleared() must not delete it while files are still being moved out of it.
        ready = null
        _state.value = BackupUiState.Restoring
        viewModelScope.launch {
            val result = try {
                service.restore(archive)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RestoreResult.Failed(e)
            }
            _state.value = when (result) {
                is RestoreResult.Restored -> {
                    applyLanguage(result.appLanguageTag)
                    BackupUiState.Restored(result.preview)
                }
                RestoreResult.AlreadyRestored -> BackupUiState.Error(R.string.backup_error_already_restored)
                is RestoreResult.Failed -> BackupUiState.Error(R.string.backup_error_restore)
            }
        }
    }

    /** Applies the backup's language only when the learner has not chosen one on this phone. */
    private fun applyLanguage(tag: String?) {
        if (tag.isNullOrBlank() || locales.current() != AppLanguage.SYSTEM) return
        locales.set(AppLanguage.fromTags(tag))
    }

    /** Closes any dialog that is not mid-work. Leaving a preview without restoring discards its scratch copy. */
    fun dismiss() {
        if (busy()) return
        discardReady()
        _state.value = BackupUiState.Idle
    }

    private fun discardReady() {
        ready?.let { service.discard(it) }
        ready = null
    }

    override fun onCleared() {
        discardReady()
    }
}
