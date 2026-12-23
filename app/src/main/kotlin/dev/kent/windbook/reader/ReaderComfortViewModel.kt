package dev.kent.windbook.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.model.ReaderBrightness
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Reading choices that belong to the phone, not to a book. */
@HiltViewModel
class ReaderComfortViewModel @Inject constructor(private val preferences: LibraryPreferences) : ViewModel() {
    /** null until the store has answered, so that a line turned off never flashes up. */
    val showPagesLeft: StateFlow<Boolean?> = preferences.showPagesLeft.map<Boolean, Boolean?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val light = MutableStateFlow<ReaderBrightness?>(null)

    /** null until the store has answered. */
    val brightness: StateFlow<ReaderBrightness?> = light

    init {
        viewModelScope.launch { preferences.brightness.first().let { stored -> light.compareAndSet(null, stored) } }
    }

    /** Shown at once; written only when [keep] says that the finger has left the slider. */
    fun setBrightness(value: ReaderBrightness, keep: Boolean) {
        light.value = value
        if (keep) viewModelScope.launch { preferences.setBrightness(value) }
    }

    fun setShowPagesLeft(show: Boolean) {
        viewModelScope.launch { preferences.setShowPagesLeft(show) }
    }
}
