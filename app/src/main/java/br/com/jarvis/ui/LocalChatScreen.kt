package br.com.jarvis.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import br.com.jarvis.ChatState
import br.com.jarvis.ChatViewModel
import br.com.jarvis.MemoryNotice
import br.com.jarvis.VoicePhase
import br.com.jarvis.R
import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.LlamaModel
import kotlin.math.roundToInt

@Composable
internal fun LocalChatScreen(state: ChatState, model: ChatViewModel, onStartVoice: () -> Unit) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val busy = state.busy
    ModelPanel(state, model, busy)

    state.error?.let { error ->
        Text(stringResource(error.label), color = MaterialTheme.colorScheme.error)
    }
    if (state.managing) LinearProgressIndicator(Modifier.fillMaxWidth())

    JarvisPanel {
        Text(stringResource(R.string.chat_session), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.chat_text_only), color = Steel)
        state.memoryNotice?.let {
            val label = if (it == MemoryNotice.Credential) R.string.memory_chat_secret else R.string.memory_storage_error
            Text(stringResource(label), color = Steel)
        }
        state.toolResult?.let { result ->
            Text(stringResource(R.string.tool_receipt, result.message), color = Cyan)
            if (result.cached) Text(stringResource(R.string.internet_cached), color = Steel)
            result.sources.forEach { source ->
                Text(stringResource(R.string.internet_source, source.title, source.url), color = Steel)
            }
        }
        run {
            val activeVoice = state.voice.phase != VoicePhase.Idle
            TextButton(
                onClick = if (activeVoice) model::stopVoice else onStartVoice,
                enabled = activeVoice || !busy,
            ) { Text(stringResource(when {
                state.voice.phase == VoicePhase.Speaking -> R.string.speech_stop
                activeVoice -> R.string.voice_stop
                else -> R.string.voice_start
            })) }
            VoiceStatus(state.voice, showResponse = false, onAllowSystem = model::allowSystemRecognition)
        }
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue, state.pending, state.turns.size) {
            if (scroll.maxValue != Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue)
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.turns.isEmpty() && state.unsaved == null && state.pending == null) Text(stringResource(R.string.chat_empty))
            state.turns.forEach {
                Message(R.string.ai_user, it.user)
                Message(R.string.app_name, it.assistant.ifBlank { stringResource(R.string.ai_empty_reply) })
            }
            state.pending?.let {
                Message(R.string.ai_user, it)
                Message(R.string.app_name, state.partial.ifBlank { stringResource(R.string.ai_generating) })
            }
            state.unsaved?.let {
                Message(R.string.ai_user, it.user)
                Message(R.string.app_name, it.assistant)
            }
        }
        run {
            OutlinedTextField(
                value = state.draft,
                onValueChange = model::edit,
                label = { Text(stringResource(R.string.ai_message)) },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 4,
                enabled = !busy,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.pending == null) {
                    Button(onClick = model::send, enabled = !busy && state.draft.isNotBlank()) {
                        Text(stringResource(R.string.ai_send))
                    }
                } else if (state.voice.phase == VoicePhase.Idle) {
                    Button(onClick = model::cancel) { Text(stringResource(R.string.ai_stop)) }
                }
                if (state.turns.isNotEmpty() || state.unsaved != null) {
                    TextButton(onClick = { confirmClear = true }, enabled = !busy) { Text(stringResource(R.string.ai_clear)) }
                }
            }
        }
        state.metrics?.let {
            Text(stringResource(R.string.ai_timing, it.loadMillis, it.generationMillis), color = Steel)
            it.firstTextMillis?.let { value -> Text(stringResource(R.string.ai_first_text, value), color = Steel) }
            it.generatedTokens?.let { value -> Text(stringResource(R.string.ai_generated, value), color = Steel) }
            it.decodeTokensPerSecond?.let { value -> Text(stringResource(R.string.ai_rate, value), color = Steel) }
            Text(
                stringResource(R.string.ai_ram, it.availableRamBeforeBytes / 1048576, it.availableRamAfterBytes / 1048576),
                color = Steel,
            )
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.ai_clear)) },
            text = { Text(stringResource(R.string.memory_clear_confirm)) },
            confirmButton = {
                Button(onClick = {
                    confirmClear = false
                    model.clear()
                }) { Text(stringResource(R.string.memory_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.tool_decline)) } },
        )
    }
}

@Composable
private fun Message(author: Int, text: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(author), style = MaterialTheme.typography.labelLarge, color = Cyan)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ModelPanel(state: ChatState, model: ChatViewModel, busy: Boolean) {
    val context = LocalContext.current
    var program by rememberSaveable(state.model) { mutableStateOf<Uri?>(null) }
    var tokenizer by rememberSaveable(state.model) { mutableStateOf<Uri?>(null) }
    var accepted by rememberSaveable(state.model) { mutableStateOf(false) }
    var browserUnavailable by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    val pickProgram = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { program = it }
    val pickTokenizer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { tokenizer = it }

    JarvisPanel {
        Text(stringResource(R.string.ai_model), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LlamaModel.entries.forEach { candidate ->
                FilterChip(
                    selected = state.model == candidate,
                    onClick = { model.select(candidate) },
                    enabled = !busy,
                    label = { Text(stringResource(if (candidate == LlamaModel.OneB) R.string.ai_1b else R.string.ai_3b)) },
                )
            }
        }
        Text(state.model.displayName, color = Steel)
        if (state.model !in state.installed) {
            Text(stringResource(R.string.ai_import_help), color = Steel)
            val pages = listOf(
                R.string.ai_access to state.model.accessPage,
                R.string.ai_exports to "https://huggingface.co/software-mansion/Llama-3.2-ExecuTorch",
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.forEach { (label, address) ->
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
                            browserUnavailable = false
                        } catch (_: ActivityNotFoundException) {
                            browserUnavailable = true
                        }
                    }, enabled = !busy) { Text(stringResource(label)) }
                }
            }
            if (browserUnavailable) Text(stringResource(R.string.ai_no_browser), color = Steel)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val label = stringResource(R.string.ai_license)
                Checkbox(
                    checked = accepted,
                    onCheckedChange = { accepted = it },
                    enabled = !busy,
                    modifier = Modifier.semantics { contentDescription = label },
                )
                Text(label)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { pickProgram.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(stringResource(if (program == null) R.string.ai_pick_program else R.string.ai_program_ready))
                }
                TextButton(onClick = { pickTokenizer.launch(arrayOf("*/*")) }, enabled = !busy) {
                    Text(stringResource(if (tokenizer == null) R.string.ai_pick_tokenizer else R.string.ai_tokenizer_ready))
                }
            }
            val sourceProgram = program
            val sourceTokenizer = tokenizer
            Button(
                onClick = {
                    if (sourceProgram != null && sourceTokenizer != null) {
                        model.importModel(state.model, sourceProgram, sourceTokenizer)
                    }
                },
                enabled = !busy && accepted && sourceProgram != null && sourceTokenizer != null,
            ) { Text(stringResource(R.string.ai_import)) }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { options = !options }) { Text(stringResource(R.string.ai_options)) }
                TextButton(onClick = { remove = true }, enabled = !busy) { Text(stringResource(R.string.ai_remove)) }
            }
            if (options) {
                Text(stringResource(R.string.ai_temperature, state.temperature))
                Slider(state.temperature, model::temperature, enabled = !busy, valueRange = 0f..2f, steps = 19)
                Text(stringResource(R.string.ai_token_limit, state.maxTokens))
                Slider(
                    state.maxTokens.toFloat(),
                    { model.maxTokens(it.roundToInt()) },
                    enabled = !busy,
                    valueRange = 16f..512f,
                    steps = 30,
                )
            }
        }
    }
    if (remove) {
        AlertDialog(
            onDismissRequest = { remove = false },
            title = { Text(stringResource(R.string.ai_remove)) },
            text = { Text(stringResource(R.string.ai_remove_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    remove = false
                    model.removeModel(state.model)
                }) { Text(stringResource(R.string.ai_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { remove = false }) { Text(stringResource(R.string.ai_keep)) }
            },
        )
    }
}

internal val AIError.label: Int
    get() = when (this) {
        AIError.UnsupportedDevice -> R.string.ai_error_abi
        AIError.ModelMissing -> R.string.ai_error_missing
        AIError.AlreadyInstalled -> R.string.ai_error_installed
        AIError.InvalidArtifact -> R.string.ai_error_artifact
        AIError.Storage -> R.string.ai_error_storage
        AIError.LowMemory -> R.string.ai_error_ram
        AIError.ContextTooLong -> R.string.ai_error_context
        AIError.Runtime -> R.string.ai_error_runtime
        AIError.Timeout -> R.string.ai_error_timeout
    }
