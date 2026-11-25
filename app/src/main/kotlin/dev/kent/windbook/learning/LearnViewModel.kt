package dev.kent.windbook.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.db.VocabularyRow
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.data.learning.LearningRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class LearnViewModel @Inject constructor(db: WindBookDatabase) : ViewModel() {
    private val repository = LearningRepository(db)
    val words: StateFlow<List<VocabularyRow>?> =
        repository.vocabulary().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _deletionFailed = MutableStateFlow(false)
    val deletionFailed = _deletionFailed.asStateFlow()

    fun deleteWord(id: String) {
        viewModelScope.launch {
            try {
                repository.deleteWord(id)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _deletionFailed.value = true
            }
        }
    }

    fun dismissDeletionFailure() {
        _deletionFailed.value = false
    }
}
