package dev.kent.windbook.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.LibraryRepository
import dev.kent.windbook.core.data.importer.BookImporter
import dev.kent.windbook.core.data.importer.ImportError
import dev.kent.windbook.core.data.importer.ImportResult
import dev.kent.windbook.core.model.LibraryItem
import dev.kent.windbook.core.model.LibraryLayout
import dev.kent.windbook.core.model.LibraryQuery
import dev.kent.windbook.core.model.LibrarySort
import dev.kent.windbook.core.model.ReadingStatus
import dev.kent.windbook.core.model.BookFormat
import dev.kent.windbook.core.model.StatusFilter
import dev.kent.windbook.core.model.continueReading
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val items: List<LibraryItem> = emptyList(),
    val continueReading: LibraryItem? = null,
    val query: String = "",
    val filter: StatusFilter = StatusFilter.ALL,
    /** Selected formats, already limited to formats that still exist in the library. */
    val formats: Set<BookFormat> = emptySet(),
    /** Formats present anywhere in the library, in enum order. */
    val availableFormats: List<BookFormat> = emptyList(),
    val sort: LibrarySort = LibrarySort.RECENT,
    val layout: LibraryLayout = LibraryLayout.GRID,
    val isImporting: Boolean = false,
    /** True until the library has been read once, so a full library is never called empty at start. */
    val isLoading: Boolean = true,
    val isLibraryEmpty: Boolean = true,
    /** Every book in the library, ignoring search and filter (header count). */
    val bookCount: Int = 0,
)

sealed interface LibraryMessage {
    data class Imported(val count: Int) : LibraryMessage
    data class AlreadyInLibrary(val bookId: String) : LibraryMessage
    data class ImportFailed(val name: String?, val error: ImportError) : LibraryMessage
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val preferences: LibraryPreferences,
    private val importer: BookImporter,
    private val sources: ImportSourceFactory,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(StatusFilter.ALL)
    private val formats = MutableStateFlow<Set<BookFormat>>(emptySet())
    private val importing = MutableStateFlow(false)
    private val _messages = Channel<LibraryMessage>(Channel.BUFFERED)

    val messages: Flow<LibraryMessage> = _messages.receiveAsFlow()

    val state: StateFlow<LibraryUiState> = combine(
        repository.observeLibrary(),
        query,
        filter,
        formats,
        preferences.sort,
        preferences.layout,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val all = values[0] as List<LibraryItem>
        val text = values[1] as String
        val statusFilter = values[2] as StatusFilter
        @Suppress("UNCHECKED_CAST")
        val selectedFormats = values[3] as Set<BookFormat>
        val sort = values[4] as LibrarySort
        val layout = values[5] as LibraryLayout
        val available = BookFormat.entries.filter { format -> all.any { it.book.format == format } }
        // A format that vanished from the library must not keep hiding everything.
        val effective = selectedFormats.intersect(available.toSet())
        LibraryUiState(
            items = LibraryQuery(text, sort, statusFilter, effective).apply(all),
            continueReading = continueReading(all),
            query = text,
            filter = statusFilter,
            formats = effective,
            availableFormats = available,
            sort = sort,
            layout = layout,
            isLoading = false,
            isLibraryEmpty = all.isEmpty(),
            bookCount = all.size,
        )
    }.combine(importing) { state, busy -> state.copy(isImporting = busy) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun onQueryChange(text: String) = query.update { text }

    fun onFilterChange(value: StatusFilter) = filter.update { value }

    fun onFormatToggle(format: BookFormat) = formats.update { if (format in it) it - format else it + format }

    fun onSortChange(sort: LibrarySort) {
        viewModelScope.launch { preferences.setSort(sort) }
    }

    fun onLayoutChange(layout: LibraryLayout) {
        viewModelScope.launch { preferences.setLayout(layout) }
    }

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            importing.value = true
            var imported = 0
            try {
                for (uri in uris) {
                    val source = try {
                        sources.create(uri)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // One unreadable file must not stop the rest of a multi-file import.
                        _messages.send(LibraryMessage.ImportFailed(null, ImportError.READ_FAILED))
                        continue
                    }
                    when (val result = importer.import(source)) {
                        is ImportResult.Imported -> imported++
                        is ImportResult.Duplicate -> _messages.send(LibraryMessage.AlreadyInLibrary(result.bookId))
                        is ImportResult.Failed -> _messages.send(LibraryMessage.ImportFailed(source.displayName, result.error))
                    }
                }
                if (imported > 0) _messages.send(LibraryMessage.Imported(imported))
            } finally {
                importing.value = false
            }
        }
    }

    fun setStatus(bookId: String, status: ReadingStatus) {
        viewModelScope.launch { repository.setStatus(bookId, status) }
    }

    fun delete(bookId: String) {
        viewModelScope.launch { repository.delete(bookId) }
    }
}
