package br.com.jarvis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.com.jarvis.R
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.ai.ProviderUsage
import br.com.jarvis.hybrid.HybridAIEngine
import br.com.jarvis.hybrid.ProviderDiagnostic
import br.com.jarvis.hybrid.ProviderProblem
import kotlinx.coroutines.launch

@Composable
internal fun AIProviderSettings(engine: HybridAIEngine, busy: Boolean) {
    val active by engine.selected.collectAsStateWithLifecycle()
    val usage by engine.usage.collectAsStateWithLifecycle()
    val technicalHistory by engine.technicalHistory.collectAsStateWithLifecycle()
    val diagnostic by engine.geminiDiagnostic.collectAsStateWithLifecycle()
    var selection by remember(active) { mutableStateOf(active) }
    var key by remember(selection) { mutableStateOf("") }
    var history by remember(selection) { mutableStateOf(false) }
    var memory by remember(selection) { mutableStateOf(false) }
    var paidConsent by remember(selection) { mutableStateOf(false) }
    var maxCalls by remember(selection) { mutableStateOf(4) }
    var error by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cloud = selection == AIProvider.Gemini || selection == AIProvider.OpenAI
    val enabled = !busy && !saving && diagnostic != ProviderDiagnostic.Testing
    LaunchedEffect(engine, active, selection) {
        val saved = engine.options()
        if (selection == saved.provider) {
            history = saved.shareHistory
            memory = saved.shareMemory
            maxCalls = saved.maxCalls
        }
    }
    JarvisPanel {
        Text(stringResource(R.string.ai_provider_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.ai_provider_active, stringResource(active.label)), color = Steel)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(AIProvider.Gemini, AIProvider.Llama, AIProvider.Offline, AIProvider.OpenAI).forEach { provider ->
                FilterChip(selected = selection == provider, onClick = { selection = provider; error = false },
                    enabled = enabled, label = { Text(stringResource(provider.label)) })
            }
        }
        if (cloud) {
            Text(stringResource(if (selection == AIProvider.Gemini) R.string.ai_gemini_notice else R.string.ai_openai_notice), color = Steel)
            OutlinedTextField(key, { key = it.take(512) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.ai_provider_key)) }, singleLine = true, enabled = enabled,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
            FilterChip(selected = history, onClick = { history = !history }, enabled = enabled,
                label = { Text(stringResource(R.string.ai_share_history)) })
            if (selection == AIProvider.Gemini) {
                FilterChip(selected = memory, onClick = { memory = !memory }, enabled = enabled,
                    label = { Text(stringResource(R.string.ai_share_memory)) })
                Text(stringResource(R.string.ai_call_limit))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 4, 6, 8).forEach { limit ->
                        FilterChip(selected = maxCalls == limit, onClick = { maxCalls = limit }, enabled = enabled,
                            label = { Text(limit.toString()) })
                    }
                }
            } else {
                FilterChip(selected = paidConsent, onClick = { paidConsent = !paidConsent }, enabled = enabled,
                    label = { Text(stringResource(R.string.ai_paid_consent)) })
            }
            val totals = usage[selection] ?: ProviderUsage()
            Text(stringResource(R.string.ai_provider_usage, totals.requests, totals.inputTokens, totals.outputTokens),
                color = Steel, style = MaterialTheme.typography.bodySmall)
            if (selection == AIProvider.Gemini && active == AIProvider.Gemini) {
                TextButton(onClick = { scope.launch { engine.testGemini() } }, enabled = enabled) {
                    Text(stringResource(R.string.ai_gemini_test))
                }
                GeminiDiagnostic(diagnostic)
            }
        } else {
            Text(stringResource(R.string.ai_local_removes_key), color = Steel)
        }
        if (error) Text(stringResource(R.string.ai_provider_save_error), color = MaterialTheme.colorScheme.error)
        Button(onClick = {
            saving = true
            scope.launch {
                try {
                    error = !engine.configure(selection, key, history, memory, maxCalls)
                    if (!error) key = ""
                } finally {
                    saving = false
                }
            }
        }, enabled = enabled && (!cloud || key.isNotBlank() || selection == active) &&
            (selection != AIProvider.OpenAI || paidConsent)) {
            Text(stringResource(R.string.ai_provider_apply))
        }
        FilterChip(selected = technicalHistory,
            onClick = { engine.recordTechnicalHistory(!technicalHistory) },
            label = { Text(stringResource(R.string.ai_technical_history)) })
    }
}

@Composable
private fun GeminiDiagnostic(diagnostic: ProviderDiagnostic?) {
    when (diagnostic) {
        null -> Unit
        ProviderDiagnostic.Testing -> Text(stringResource(R.string.ai_gemini_testing))
        ProviderDiagnostic.Success -> Text(stringResource(R.string.ai_gemini_connected), color = MaterialTheme.colorScheme.primary)
        is ProviderDiagnostic.Failure -> {
            val label = stringResource(diagnostic.problem.label)
            val status = diagnostic.httpStatus
            Text(if (status == null) label else stringResource(R.string.ai_gemini_http, status, label),
                color = MaterialTheme.colorScheme.error)
        }
    }
}

private val ProviderProblem.label: Int
    get() = when (this) {
        ProviderProblem.Connection -> R.string.ai_gemini_network
        ProviderProblem.Dns -> R.string.ai_gemini_dns
        ProviderProblem.Tls -> R.string.ai_gemini_tls
        ProviderProblem.Timeout -> R.string.ai_gemini_timeout
        ProviderProblem.Credential -> R.string.ai_provider_auth
        ProviderProblem.Quota -> R.string.ai_provider_quota
        ProviderProblem.Request -> R.string.ai_gemini_invalid_request
        ProviderProblem.Model -> R.string.ai_gemini_model_unavailable
        ProviderProblem.Region -> R.string.ai_gemini_precondition
        ProviderProblem.Unavailable -> R.string.ai_provider_unavailable
        ProviderProblem.OutputLimit -> R.string.ai_gemini_output_limit
        ProviderProblem.Blocked -> R.string.ai_gemini_blocked
        ProviderProblem.Response -> R.string.ai_gemini_response
    }

private val AIProvider.label: Int
    get() = when (this) {
        AIProvider.Offline -> R.string.ai_provider_offline
        AIProvider.Llama -> R.string.ai_provider_llama
        AIProvider.Gemini -> R.string.ai_provider_gemini
        AIProvider.OpenAI -> R.string.ai_provider_openai
    }
