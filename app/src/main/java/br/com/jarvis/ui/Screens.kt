package br.com.jarvis.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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

    JarvisPanel {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CoreDisplay(state, animate)
            val action = stringResource(when {
                chat.voice.phase == VoicePhase.Speaking -> R.string.speech_stop
                activeVoice -> R.string.voice_stop
                else -> R.string.voice_start
            })
            FilledIconButton(
                onClick = if (activeVoice) onStopVoice else onStartVoice,
                enabled = activeVoice || !chat.busy,
                modifier = Modifier.size(64.dp).semantics { contentDescription = action },
            ) {
                MicrophoneGlyph(activeVoice)
            }
            Text(action, color = Cyan, style = MaterialTheme.typography.labelLarge)
            if (!chat.hasModel) Text(stringResource(R.string.voice_model_needed), color = Steel)
            VoiceStatus(chat.voice, showResponse = true, onAllowSystem = onAllowSystem)
            chat.toolResult?.let { result ->
                Text(stringResource(R.string.tool_receipt, result.message), color = Cyan)
                if (result.cached) Text(stringResource(R.string.internet_cached), color = Steel)
                result.sources.forEach { source ->
                    Text(stringResource(R.string.internet_source, source.title, source.url), color = Steel)
                }
            }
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
                Text(stringResource(active.label), color = active.tint, style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Text(stringResource(state.label), color = state.tint, style = MaterialTheme.typography.titleMedium)
        }
    }
    SoundWave(state, animate, Modifier.widthIn(max = 230.dp).fillMaxWidth().height(34.dp))
}

@Composable
private fun MicrophoneGlyph(stop: Boolean) {
    val ink = MaterialTheme.colorScheme.onPrimary
    Canvas(Modifier.size(24.dp)) {
        val stroke = 2.dp.toPx()
        if (stop) {
            drawRoundRect(ink, Offset(size.width * .25f, size.height * .25f), size * .5f, CornerRadius(stroke))
        } else {
            drawRoundRect(
                ink,
                Offset(size.width * .34f, size.height * .08f),
                Size(size.width * .32f, size.height * .53f),
                CornerRadius(size.width * .16f),
                style = Stroke(stroke),
            )
            drawArc(
                ink, 0f, 180f, false,
                Offset(size.width * .17f, size.height * .20f),
                Size(size.width * .66f, size.height * .57f),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            drawLine(ink, Offset(center.x, size.height * .77f), Offset(center.x, size.height * .94f), stroke, StrokeCap.Round)
        }
    }
}

@Composable
internal fun SkillsScreen() {
    InfoPanel(R.string.skill_core_title, R.string.skill_core_description)
    InfoPanel(R.string.skill_memory_title, R.string.skill_memory_description)
    InfoPanel(R.string.skill_tools_title, R.string.skill_tools_description)
}

@Composable
internal fun MemoriesScreen(homeState: HomeState, onRetry: () -> Unit) {
    JarvisPanel {
        Text(stringResource(R.string.memory_preference), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(acknowledgementLabel(homeState)), color = Steel)
        if (homeState == HomeState.MemoryError) {
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
        }
    }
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

private fun acknowledgementLabel(state: HomeState): Int = when (state) {
    HomeState.Loading -> R.string.loading
    HomeState.Introduction -> R.string.memory_unacknowledged
    HomeState.Home -> R.string.memory_acknowledged
    HomeState.MemoryError -> R.string.memory_error
}
