package dev.kent.windbook.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.LibraryPreferences
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Reading choices that belong to the phone, not to a book. */
@HiltViewModel
class ReaderComfortViewModel @Inject constructor(private val preferences: LibraryPreferences) : ViewModel() {
    /** null until the store has answered, so that a line turned off never flashes up. */
    val showPagesLeft: StateFlow<Boolean?> = preferences.showPagesLeft.map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setShowPagesLeft(show: Boolean) {
        viewModelScope.launch { preferences.setShowPagesLeft(show) }
    }
}
