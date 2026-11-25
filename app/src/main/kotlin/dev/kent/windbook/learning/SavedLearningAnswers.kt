package dev.kent.windbook.learning

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kent.windbook.R
import dev.kent.windbook.notes.NotesViewModel
import dev.kent.windbook.core.data.learning.LearningAnswer

@Composable
fun SavedLearningAnswers(notes:NotesViewModel,annotationId:String) {
    val records by remember(notes,annotationId) {notes.learning.answers(annotationId)}.collectAsStateWithLifecycle(emptyList())
    if(records.isEmpty()) return
    var expanded by rememberSaveable(annotationId) {mutableStateOf(false)}
    TextButton(onClick={expanded=!expanded}) {Text(stringResource(R.string.ai_answers))}
    if(expanded) records.forEach {record ->
        val answer=remember(record.payload) {runCatching {LearningAnswer.parse(record.payload)}.getOrNull()}
        if(answer==null) Text(stringResource(R.string.ai_error_response)) else {
            Text(stringResource(R.string.ai_generated))
            LearningAnswerSections(answer,onWord={notes.saveWord(record.id,it)})
        }
    }
}
