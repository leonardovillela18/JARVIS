package br.com.jarvis.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import br.com.jarvis.HomeState
import br.com.jarvis.R
import br.com.jarvis.ChatState
import br.com.jarvis.VoicePhase

private val panelShape = RoundedCornerShape(22.dp)

@Composable
internal fun JarvisPanel(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }

    if (onClick == null) {
        Surface(shape = panelShape, color = Navy, border = BorderStroke(1.dp, Frame), content = body)
    } else {
        Surface(onClick = onClick, shape = panelShape, color = Navy, border = BorderStroke(1.dp, Frame), content = body)
    }
}

@Composable
internal fun HomeScreen(
    homeState: HomeState,
    animate: Boolean,
    onAcknowledge: () -> Unit,
    onRetry: () -> Unit,
    chat: ChatState,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onAllowSystem: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeVoice = chat.voice.phase != VoicePhase.Idle
    val state = if (chat.toolExecuting) CoreState.Executing else when (chat.voice.phase) {
        VoicePhase.Preparing, VoicePhase.Transcribing, VoicePhase.Responding -> CoreState.Processing
        VoicePhase.Listening -> CoreState.Listening
        VoicePhase.Speaking -> CoreState.Speaking
        VoicePhase.Idle -> when {
            chat.error != null || chat.voice.failure != null || chat.voice.speechFailure != null ||
                homeState == HomeState.MemoryError -> CoreState.Error
            chat.pending != null -> CoreState.Processing
            else -> CoreState.Idle
        }
    }

    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.widthIn(max = 388.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
            JarvisCore(state, animate, Modifier.fillMaxWidth())
            val action = stringResource(when {
                chat.voice.phase == VoicePhase.Speaking -> R.string.speech_stop
                activeVoice -> R.string.voice_stop
                else -> R.string.voice_start
            })
            val status = stringResource(state.label)
            val coreLabel = stringResource(R.string.app_name)
            Box(
                Modifier.fillMaxWidth(.46f).aspectRatio(1f).clip(CircleShape)
                    .clickable(enabled = activeVoice || !chat.busy, role = Role.Button, onClickLabel = action,
                        onClick = if (activeVoice) onStopVoice else onStartVoice)
                    .semantics {
                        contentDescription = coreLabel
                        stateDescription = status
                        liveRegion = LiveRegionMode.Polite
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (state.hasWaveform) {
                    SoundWave(state, animate, Modifier.fillMaxWidth(.64f).height(36.dp))
                } else {
                    Text(stringResource(R.string.core_wordmark), color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp, maxLines = 1)
                }
            }
        }
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val agentStatus = if (chat.toolExecuting) R.string.core_executing else chat.agentPhase?.label
            agentStatus?.let { Text(stringResource(it), color = Steel, style = MaterialTheme.typography.bodySmall) }
            VoiceStatus(chat.voice, showFinalTranscript = true, onAllowSystem = onAllowSystem)
            if (chat.error != null) Text(stringResource(chat.error.label), color = MaterialTheme.colorScheme.error)
        }
    }

    when (homeState) {
        HomeState.Loading -> InfoPanel(R.string.loading)
        HomeState.Introduction -> JarvisPanel {
            Text(stringResource(R.string.welcome), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.introduction), color = Steel)
            Button(onClick = onAcknowledge) { Text(stringResource(R.string.continue_label)) }
        }
        HomeState.MemoryError -> JarvisPanel {
            Text(stringResource(R.string.memory_error))
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
        HomeState.Home -> Unit
    }
}

@Composable
private fun CoreDisplay(state: CoreState, animate: Boolean) {
    JarvisCore(state, animate, Modifier.widthIn(max = 264.dp).fillMaxWidth())
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.Center) {
        if (animate) {
            Crossfade(state, label = "core status") { active ->
                Text(stringResource(active.label), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Text(stringResource(state.label), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        }
    }
    SoundWave(state, animate, Modifier.widthIn(max = 230.dp).fillMaxWidth().height(34.dp))
}

@Composable
internal fun SettingsScreen(animate: Boolean, onAnimate: (Boolean) -> Unit) {
    JarvisPanel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.settings_motion), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_motion_description), color = Steel)
            }
            val label = stringResource(R.string.settings_motion)
            Switch(
                checked = animate,
                onCheckedChange = onAnimate,
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

@Composable
internal fun DiagnosticsScreen(
    homeState: HomeState,
    state: CoreState,
    animate: Boolean,
    onPreview: (CoreState) -> Unit,
) {
    val storageStatus = when (homeState) {
        HomeState.Loading -> R.string.loading
        HomeState.MemoryError -> R.string.memory_error
        HomeState.Introduction, HomeState.Home -> R.string.diagnostics_storage_ready
    }
    InfoPanel(R.string.diagnostics_storage, storageStatus)
    JarvisPanel {
        Text(stringResource(R.string.diagnostics_demo), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.diagnostics_demo_description), color = Steel)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CoreState.entries.forEach { option -> StateChip(option, option == state) { onPreview(option) } }
        }
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CoreDisplay(state, animate)
        }
    }
}

@Composable
private fun InfoPanel(title: Int, description: Int? = null) {
    JarvisPanel {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        description?.let { Text(stringResource(it), color = Steel) }
    }
}
