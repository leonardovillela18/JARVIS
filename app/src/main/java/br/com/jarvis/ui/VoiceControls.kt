package br.com.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.VoicePreferences
import br.com.jarvis.ChatState
import br.com.jarvis.ChatViewModel
import br.com.jarvis.R
import br.com.jarvis.VoicePhase
import br.com.jarvis.VoiceState
import br.com.jarvis.WakeState
import br.com.jarvis.WakeChoice
import br.com.jarvis.WakeDiagnostic
import br.com.jarvis.speech.SpeechFailure
import br.com.jarvis.tool.AgentPhase
import br.com.jarvis.voice.OfflineRecognition
import br.com.jarvis.voice.RecognitionRoute
import br.com.jarvis.voice.VoiceFailure

@Composable
internal fun VoiceStatus(state: VoiceState, showFinalTranscript: Boolean, onAllowSystem: (Boolean) -> Unit) {
    val routeLabel = when (state.route) {
        RecognitionRoute.OnDevice -> null
        RecognitionRoute.System -> R.string.voice_route_system
        null -> R.string.voice_system_next.takeIf { state.support?.route(state.allowSystem) == RecognitionRoute.System }
    }
    routeLabel?.let { Text(stringResource(it), color = Steel, style = MaterialTheme.typography.bodySmall) }
    val partial = state.phase == VoicePhase.Listening || state.phase == VoicePhase.Transcribing
    if (state.transcript.isNotBlank() && (showFinalTranscript || partial)) {
        Text(
            stringResource(
                if (partial) R.string.voice_partial else R.string.voice_transcription,
                state.transcript,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    state.failure?.let { Text(stringResource(it.label), color = MaterialTheme.colorScheme.error) }
    state.recognitionErrorCode?.let {
        Text(stringResource(R.string.voice_android_error_code, it), color = Steel,
            style = MaterialTheme.typography.bodySmall)
    }
    if (state.phase == VoicePhase.Idle && (state.localServiceFailed || state.allowSystem) &&
        state.support?.systemAvailable == true) {
        if (!state.allowSystem) {
            Text(stringResource(R.string.voice_system_audio_notice), color = Steel)
            TextButton(onClick = { onAllowSystem(true) }) { Text(stringResource(R.string.voice_allow_system)) }
        } else {
            TextButton(onClick = { onAllowSystem(false) }) { Text(stringResource(R.string.voice_retry_local)) }
        }
    }
    SpeechStatus(state)
}

@Composable
internal fun SpeechStatus(state: VoiceState) {
    state.speechFailure?.let { Text(stringResource(it.label), color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun AssistantSettings(
    selected: Boolean,
    ready: Boolean,
    state: WakeState,
    samples: Int,
    phrase: WakeChoice,
    diagnosis: WakeDiagnostic?,
    busy: Boolean,
    settingsUnavailable: Boolean,
    onSelect: () -> Unit,
    onPhrase: (WakeChoice) -> Unit,
    onTrain: () -> Unit,
    onStop: () -> Unit,
    onVerifyPhrase: () -> Unit,
    onVerifyLaunch: () -> Unit,
) {
    JarvisPanel {
        Text(stringResource(R.string.wake_title), style = MaterialTheme.typography.titleMedium)
        if (selected) {
            Text(stringResource(R.string.wake_selected))
            val phraseText = stringResource(phrase.label)
            if (!ready) Text(stringResource(R.string.wake_service_error), color = Steel)
            when (state) {
                WakeState.Training -> {
                    Text(stringResource(R.string.wake_training_count, phraseText, samples))
                    TextButton(onClick = onStop) { Text(stringResource(R.string.wake_stop)) }
                }
                WakeState.Active -> {
                    Text(stringResource(R.string.wake_active_phrase, phraseText))
                    Text(stringResource(R.string.wake_expected_background), color = Steel)
                    TextButton(onClick = onVerifyPhrase, enabled = !busy && ready && diagnosis != WakeDiagnostic.Testing) {
                        Text(stringResource(R.string.wake_verify))
                    }
                    TextButton(onClick = onStop) { Text(stringResource(R.string.wake_stop)) }
                }
                WakeState.Off, WakeState.Failed -> {
                    Text(stringResource(if (state == WakeState.Failed) R.string.wake_failed else R.string.wake_consent), color = Steel)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WakeChoice.entries.forEach { option ->
                            FilterChip(selected = option == phrase, onClick = { onPhrase(option) },
                                label = { Text(stringResource(option.label)) })
                        }
                    }
                    TextButton(onClick = onTrain, enabled = !busy && ready) {
                        Text(stringResource(R.string.wake_train_phrase, phraseText))
                    }
                }
            }
            diagnosis?.let { Text(stringResource(it.label), color = Steel) }
            TextButton(onClick = onVerifyLaunch,
                enabled = !busy && ready && state != WakeState.Training && diagnosis != WakeDiagnostic.Testing &&
                    diagnosis != WakeDiagnostic.Launching) {
                Text(stringResource(R.string.wake_test_launch))
            }
        } else {
            Text(stringResource(R.string.wake_settings_path), color = Steel)
            TextButton(onClick = onSelect) { Text(stringResource(R.string.wake_select)) }
            if (settingsUnavailable) Text(stringResource(R.string.wake_settings_unavailable),
                color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun YouTubeControlSettings(enabled: Boolean, openSettings: () -> Boolean) {
    var unavailable by remember { mutableStateOf(false) }
    JarvisPanel {
        Text(stringResource(R.string.youtube_control_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (enabled) R.string.youtube_accessibility_on else R.string.youtube_accessibility_off))
        Text(stringResource(R.string.youtube_control_help), color = Steel)
        TextButton(onClick = { unavailable = !openSettings() }) {
            Text(stringResource(R.string.youtube_accessibility_open))
        }
        if (unavailable) Text(stringResource(R.string.youtube_accessibility_unavailable),
            color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun VoiceSettings(state: ChatState, model: ChatViewModel) {
    val voice = state.voice
    val enabled = !state.busy
    JarvisPanel {
        Text(stringResource(R.string.voice_settings), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(voice.support?.offline.label), color = Steel)
        val consent = stringResource(R.string.voice_system_preference)
        Text(consent)
        Switch(
            checked = voice.allowSystem,
            onCheckedChange = model::allowSystemRecognition,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = consent },
        )
    }
    JarvisPanel {
        Text(stringResource(R.string.speech_settings), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.speech_local_only), color = Steel)
        val robotic = stringResource(R.string.speech_robotic)
        Text(robotic)
        Switch(
            checked = voice.options.robotic,
            onCheckedChange = { model.speechOptions(voice.options.copy(robotic = it)) },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = robotic },
        )
        val readTextReplies = stringResource(R.string.speech_read_text)
        Text(readTextReplies)
        Switch(
            checked = voice.speakTextReplies,
            onCheckedChange = model::speakTextReplies,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = readTextReplies },
        )
        Text(stringResource(R.string.speech_rate, voice.options.rate))
        Slider(voice.options.rate, { model.speechOptions(voice.options.copy(rate = it)) }, enabled = enabled,
            valueRange = 0.5f..2f, steps = 14)
        Text(stringResource(R.string.speech_pitch, voice.options.pitch))
        Slider(voice.options.pitch, { model.speechOptions(voice.options.copy(pitch = it)) }, enabled = enabled,
            valueRange = 0.5f..2f, steps = 14)
        TextButton(onClick = model::loadVoices, enabled = enabled && !voice.loadingVoices) {
            Text(stringResource(if (voice.loadingVoices) R.string.speech_loading else R.string.speech_load_voices))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = voice.options.voiceId == null,
                onClick = { model.speechOptions(voice.options.copy(voiceId = null)) },
                enabled = enabled,
                label = { Text(stringResource(R.string.speech_default_voice)) },
            )
            voice.voices.forEach { option ->
                FilterChip(
                    selected = voice.options.voiceId == option.id,
                    onClick = { model.speechOptions(voice.options.copy(voiceId = option.id)) },
                    enabled = enabled,
                    label = { Text(option.id) },
                )
            }
        }
        voice.speechFailure?.let { Text(stringResource(it.label), color = MaterialTheme.colorScheme.error) }
    }
}

private val OfflineRecognition?.label: Int
    get() = when (this) {
        OfflineRecognition.Installed -> R.string.voice_local_installed
        OfflineRecognition.ServiceAvailable -> R.string.voice_local_unknown
        OfflineRecognition.MissingLanguage -> R.string.voice_local_download
        OfflineRecognition.Unavailable -> R.string.voice_local_unavailable
        null -> R.string.voice_checking
    }

private val VoiceFailure.label: Int
    get() = when (this) {
        VoiceFailure.Busy -> R.string.voice_busy
        VoiceFailure.Limited -> R.string.voice_limited
        VoiceFailure.Client -> R.string.voice_client
        VoiceFailure.Server -> R.string.voice_service_error
        VoiceFailure.Uncertain -> R.string.voice_uncertain
        VoiceFailure.Permission -> R.string.voice_permission
        VoiceFailure.Unavailable -> R.string.voice_unavailable
        VoiceFailure.LocalUnavailable -> R.string.voice_local_required
        VoiceFailure.Language -> R.string.voice_language
        VoiceFailure.NoSpeech -> R.string.voice_no_speech
        VoiceFailure.Network -> R.string.voice_network_error
        VoiceFailure.Disconnected -> R.string.voice_disconnected
        VoiceFailure.Audio -> R.string.voice_audio_error
        VoiceFailure.Timeout -> R.string.voice_timeout
        VoiceFailure.Service -> R.string.voice_service_error
    }

private val SpeechFailure.label: Int
    get() = when (this) {
        SpeechFailure.Unavailable -> R.string.speech_unavailable
        SpeechFailure.MissingVoice -> R.string.speech_missing_voice
        SpeechFailure.Playback -> R.string.speech_error
    }

internal val AgentPhase.label: Int
    get() = when (this) {
        AgentPhase.Interpreting -> R.string.agent_interpreting
        AgentPhase.Planning -> R.string.agent_planning
        AgentPhase.Analyzing -> R.string.agent_analyzing
        AgentPhase.Responding -> R.string.agent_responding
    }

@Composable
private fun VoiceToggle(label: Int, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    val title = stringResource(label)
    Text(title)
    Switch(checked, change, enabled = enabled, modifier = Modifier.semantics { contentDescription = title })
}

@Composable
internal fun VoiceOptions(model: ChatViewModel, ready: Boolean, enabled: Boolean, restore: () -> Unit, test: () -> Unit) {
    val assistant = model.assistant
    val store = assistant.store
    val prefs by store.settings.collectAsStateWithLifecycle()
    val saved by store.saved.collectAsStateWithLifecycle()
    val error by store.error.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    val stats by assistant.audio.metrics.collectAsStateWithLifecycle()
    val wake by assistant.state.collectAsStateWithLifecycle()
    val paused by assistant.paused.collectAsStateWithLifecycle()
    val chat by model.state.collectAsStateWithLifecycle()
    val editable = enabled && loaded
    val stopped = wake == WakeState.Off || wake == WakeState.Failed
    var persist by remember(wake) { mutableStateOf(assistant.rememberProfile) }
    if (android.os.Build.VERSION.SDK_INT >= 31) JarvisPanel {
        Text(stringResource(R.string.audio_background), style = MaterialTheme.typography.titleMedium)
        VoiceToggle(R.string.audio_save, persist, editable && stopped) {
            persist = it
            assistant.rememberProfile = it
        }
        saved?.let {
            TextButton(onClick = restore, enabled = ready && editable && stopped) {
                Text(stringResource(R.string.audio_restore, stringResource(it.label)))
            }
        }
        if (saved != null || error) {
            TextButton(onClick = store::erase, enabled = editable && stopped) { Text(stringResource(R.string.audio_erase)) }
        }
        if (error) Text(stringResource(R.string.audio_storage), color = MaterialTheme.colorScheme.error)
        VoiceToggle(R.string.audio_screen, prefs.screenOff, editable) { store.update(prefs.copy(screenOff = it)) }
        VoiceToggle(R.string.audio_lock, prefs.locked, editable) { store.update(prefs.copy(locked = it)) }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            VoiceToggle(R.string.audio_combined, prefs.combined, editable) { store.update(prefs.copy(combined = it)) }
        }
        VoiceToggle(R.string.audio_calibrate, prefs.calibrate, editable) { store.update(prefs.copy(calibrate = it)) }
        VoiceToggle(R.string.audio_noise, prefs.noise, editable) { store.update(prefs.copy(noise = it)) }
        Text(stringResource(R.string.audio_sensitivity, prefs.sensitivity))
        Slider(prefs.sensitivity, { store.update(prefs.copy(sensitivity = it)) }, enabled = editable,
            valueRange = .8f..1.15f, steps = 6)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.audio_eco, R.string.audio_balanced, R.string.audio_precise).forEachIndexed { index, id ->
                FilterChip(prefs.energy == index, { store.update(prefs.copy(energy = index)) },
                    label = { Text(stringResource(id)) }, enabled = editable)
            }
        }
        Text(stringResource(R.string.audio_samsung), color = Steel)
    }
    JarvisPanel {
        Text(stringResource(R.string.audio_conversation), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.audio_window), color = Steel)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VoicePreferences.windows.forEach { seconds ->
                FilterChip(prefs.seconds == seconds, { store.update(prefs.copy(seconds = seconds)) },
                    label = { Text(if (seconds == 0) stringResource(R.string.audio_off)
                        else stringResource(R.string.audio_seconds, seconds)) }, enabled = editable)
            }
        }
        VoiceToggle(R.string.lab_interrupt,prefs.interruptible,editable) { store.update(prefs.copy(interruptible=it)) }
        VoiceToggle(R.string.audio_replies, prefs.replies, editable) { store.update(prefs.copy(replies = it)) }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            VoiceToggle(R.string.audio_tone, prefs.tone, editable) { store.update(prefs.copy(tone = it)) }
            VoiceToggle(R.string.audio_vibrate, prefs.vibrate, editable) { store.update(prefs.copy(vibrate = it)) }
        }
    }
    JarvisPanel {
        Text(stringResource(R.string.audio_diagnostics), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(stats.phase.label))
        Text(stringResource(when {
            paused -> R.string.audio_pause
            wake == WakeState.Active -> R.string.wake_active
            else -> R.string.audio_off
        }))
        Text(stringResource(if (chat.voice.route == RecognitionRoute.System) R.string.voice_route_system
            else chat.voice.support?.offline.label))
        Text(stringResource(R.string.audio_counts, stats.activations, stats.failures))
        stats.code?.let { Text(stringResource(R.string.voice_android_error_code, it)) }
        stats.latency?.let { Text(stringResource(R.string.audio_latency, it)) }
        TextButton(onClick = test, enabled = editable) { Text(stringResource(R.string.audio_test)) }
        if (chat.voice.phase != VoicePhase.Idle) {
            TextButton(onClick = model::stopVoice) { Text(stringResource(R.string.speech_stop)) }
        }
        VoiceStatus(chat.voice, true, model::allowSystemRecognition)
    }
}
