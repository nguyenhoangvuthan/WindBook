package dev.kent.windbook.learning

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.R
import dev.kent.windbook.core.model.Accent
import dev.kent.windbook.core.model.isPronounceable
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class PronunciationViewModel @Inject constructor(private val engine: PronunciationEngine) : ViewModel() {
    private val _missingVoice = MutableStateFlow<Accent?>(null)
    val missingVoice: StateFlow<Accent?> = _missingVoice.asStateFlow()
    private val _unavailable = MutableStateFlow(false)
    val unavailable: StateFlow<Boolean> = _unavailable.asStateFlow()

    fun speak(text: String) {
        viewModelScope.launch {
            val result = engine.speak(text)
            if (result is PronounceResult.NoVoice) _missingVoice.value = result.accent
            if (result is PronounceResult.NotReady) _unavailable.value = true
        }
    }

    fun dismissMissingVoice() { _missingVoice.value = null }
    fun dismissUnavailable() { _unavailable.value = false }
}

fun Accent.labelRes(): Int = when (this) {
    Accent.BRITISH -> R.string.accent_british
    Accent.AMERICAN -> R.string.accent_american
}

/**
 * Speaks [text] with the chosen English accent. Disabled for anything longer than a short phrase; [showHint] adds the
 * reason below the button (action bars pass false and keep it as the content description only).
 */
@Composable
fun PronounceButton(text: String, modifier: Modifier = Modifier, viewModel: PronunciationViewModel = hiltViewModel(),
    showHint: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding) {
    PronunciationAction(text, viewModel, modifier, showHint, contentPadding)
    PronunciationFeedback(viewModel)
}

@Composable
internal fun PronunciationAction(
    text: String,
    viewModel: PronunciationViewModel,
    modifier: Modifier = Modifier,
    showHint: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
) {
    val allowed = isPronounceable(text)
    val hint = stringResource(R.string.pronounce_too_long)
    val button = @Composable {
        TextButton(onClick = { viewModel.speak(text) }, enabled = allowed, contentPadding = contentPadding,
            modifier = modifier.semantics { if (!allowed) contentDescription = hint }) { Text(stringResource(R.string.pronounce)) }
    }
    if (showHint && !allowed) Column { button(); Text(hint, style = MaterialTheme.typography.bodySmall) } else button()
}

@Composable
internal fun PronunciationFeedback(viewModel: PronunciationViewModel) {
    val missing by viewModel.missingVoice.collectAsStateWithLifecycle()
    val unavailable by viewModel.unavailable.collectAsStateWithLifecycle()
    missing?.let { accent ->
        val context = LocalContext.current
        AlertDialog(onDismissRequest = viewModel::dismissMissingVoice,
            text = { Text(stringResource(R.string.pronounce_no_voice, stringResource(accent.labelRes()))) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.dismissMissingVoice()
                    try {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) { /* The message already explains what to install. */ }
                }) { Text(stringResource(R.string.pronounce_install)) }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissMissingVoice) { Text(stringResource(R.string.close)) } })
    }
    if (unavailable) AlertDialog(onDismissRequest = viewModel::dismissUnavailable,
        text = { Text(stringResource(R.string.pronounce_unavailable)) },
        confirmButton = { TextButton(onClick = viewModel::dismissUnavailable) { Text(stringResource(R.string.close)) } })
}
