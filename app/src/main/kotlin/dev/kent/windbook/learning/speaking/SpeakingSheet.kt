package dev.kent.windbook.learning.speaking

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kent.windbook.R
import dev.kent.windbook.core.model.PracticePhase
import dev.kent.windbook.learning.LearningTarget
import dev.kent.windbook.learning.messageRes
import kotlinx.coroutines.delay

@Composable
internal fun SpeakingReaderSession(vm: SpeakingViewModel, verified: Boolean, fingerprint: String?,
    onReturn: (LearningTarget) -> Unit) {
    val activity = LocalActivity.current
    DisposableEffect(vm, activity) {
        onDispose { if (activity?.isChangingConfigurations != true) vm.close() }
    }
    val target = vm.state.target ?: return
    LaunchedEffect(verified, fingerprint, target) {
        if (verified && fingerprint != target.fingerprint) vm.close()
    }
    if (verified && fingerprint == target.fingerprint) SpeakingSheet(vm, onReturn)
}

@Composable
internal fun SpeakingSheet(vm: SpeakingViewModel, onReturn: (LearningTarget) -> Unit) {
    val state = vm.state
    val target = state.target ?: return
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, vm) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) vm.interrupt() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); vm.interrupt() }
    }
    key(target, state.band) {
        var denied by rememberSaveable { mutableStateOf(false) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (vm.state.target == target && vm.state.band == state.band) {
                denied = !granted
                if (granted) vm.start(true)
            }
        }
        val record = {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                vm.start(true)
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
        val config = LocalConfiguration.current
        val prompts = remember(state.band, config) { state.band?.let { speakingPrompt(context, it) } }
        var notes by rememberSaveable { mutableStateOf("") }
        Dialog(onDismissRequest = vm::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                key(state.turn.phase) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.speak_goal), style = MaterialTheme.typography.titleLarge)
                        when (state.turn.phase) {
                            PracticePhase.PREPARE -> {
                                Text(target.quote, maxLines = 8)
                                BandPicker(state.band, vm::choose)
                                if (prompts != null) {
                                    Text(prompts.prompt, style = MaterialTheme.typography.titleMedium)
                                    var hints by rememberSaveable { mutableIntStateOf(0) }
                                    prompts.hints.take(hints).forEach { Text(it) }
                                    if (hints < prompts.hints.size) TextButton(onClick = { hints++ }) {
                                        Text(stringResource(R.string.speak_hint))
                                    }
                                    Text(stringResource(R.string.speak_prep_time))
                                    OutlinedTextField(value = notes, onValueChange = { notes = it }, maxLines = 3,
                                        label = { Text(stringResource(R.string.speak_notes)) })
                                    StartButtons({ vm.start(false) }, record)
                                }
                            }
                            PracticePhase.SPEAK -> {
                                prompts?.let { Text(it.prompt) }
                                if (notes.isNotBlank()) Text(notes)
                                val seconds by produceState(0, state.startedAt) {
                                    while (true) {
                                        value = ((vm.clock() - state.startedAt) / 1000).toInt().coerceAtLeast(0)
                                        delay(250)
                                    }
                                }
                                Text(stringResource(R.string.speak_clock, seconds / 60, seconds % 60),
                                    style = MaterialTheme.typography.displayMedium)
                                Text(stringResource(if (state.recording) R.string.speak_recording else R.string.speak_no_mic))
                                Button(onClick = vm::finish) { Text(stringResource(R.string.speak_finish)) }
                                TextButton(onClick = vm::interrupt) { Text(stringResource(R.string.speak_cancel)) }
                            }
                            PracticePhase.REVIEW -> if (prompts != null) {
                                Text(stringResource(R.string.speak_review), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.speak_review_tip))
                                repeat(state.recordings) { index ->
                                    TextButton(onClick = { vm.play(index) }) {
                                        Text(stringResource(if (index == 0) R.string.speak_play_first else R.string.speak_play_latest))
                                    }
                                }
                                Text(stringResource(R.string.speak_disclosure))
                                OutlinedButton(onClick = vm::passage, enabled = !state.busy) { Text(stringResource(R.string.speak_own)) }
                                if (state.busy) Text(stringResource(R.string.speak_wait))
                                state.failure?.let { Text(stringResource(it.messageRes())) }
                                if (state.answerVisible) state.answer?.let { Text(it) }
                                OutlinedButton(onClick = vm::otherTopic) { Text(stringResource(R.string.speak_other)) }
                                if (state.otherVisible) {
                                    var example by rememberSaveable { mutableIntStateOf(0) }
                                    Text(prompts.examples[example])
                                    TextButton(onClick = { example = 1 - example }) { Text(stringResource(R.string.speak_switch)) }
                                }
                                if (requireNotNull(state.band) >= 14)
                                    Text(stringResource(if (state.band >= 16) R.string.speak_follow_advanced else R.string.speak_follow))
                                StartButtons({ vm.start(false) }, record)
                            }
                        }
                        if (denied) Text(stringResource(R.string.speak_permission))
                        if (state.audioFailed) Text(stringResource(R.string.speak_audio_error))
                        TextButton(onClick = { vm.close(); onReturn(target) }) { Text(stringResource(R.string.speak_return)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BandPicker(band: Int?, choose: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) {
            Text(if (band == null) stringResource(R.string.speak_pick) else stringResource(R.string.speak_band, (band / 2.0).toString()))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (target in 1..18) {
                DropdownMenuItem(text = { Text(stringResource(R.string.speak_band, (target / 2.0).toString())) },
                    onClick = { expanded = false; choose(target) })
            }
        }
    }
}

@Composable
private fun StartButtons(speak: () -> Unit, record: () -> Unit) {
    Button(onClick = speak) { Text(stringResource(R.string.speak_silent)) }
    Text(stringResource(R.string.speak_retention), style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = record) { Text(stringResource(R.string.speak_record)) }
}
