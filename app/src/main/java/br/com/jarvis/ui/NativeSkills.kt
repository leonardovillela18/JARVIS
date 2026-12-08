package br.com.jarvis.ui

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.com.jarvis.ChatState
import br.com.jarvis.VoicePhase
import br.com.jarvis.R
import br.com.jarvis.tool.ToolCall
import br.com.jarvis.tool.ToolValue

private data class Field(val key: String, val label: Int, val range: IntRange? = null)

private data class NativeSample(val name: String, val title: Int, val fields: List<Field> = emptyList())

private val contactField = Field("nome", R.string.native_contact_name)
private val aliasField = Field("apelido", R.string.native_alias_name)
private val samples = listOf(
    NativeSample("ligarLanterna", R.string.native_torch_on),
    NativeSample("desligarLanterna", R.string.native_torch_off),
    NativeSample("estadoLanterna", R.string.native_torch_state),
    NativeSample("consultarContato", R.string.native_contact_find, listOf(contactField)),
    NativeSample("discarContato", R.string.native_contact_dial, listOf(contactField)),
    NativeSample("ligacaoDiretaContato", R.string.native_contact_direct, listOf(contactField)),
    NativeSample("salvarApelidoContato", R.string.native_alias_save, listOf(aliasField, contactField)),
    NativeSample("removerApelidoContato", R.string.native_alias_remove, listOf(aliasField)),
    NativeSample("abrirDiscador", R.string.native_open_dial),
    NativeSample("abrirAplicativo", R.string.native_open_app, listOf(Field("nome", R.string.native_app_name))),
    NativeSample("abrirCamera", R.string.native_open_camera),
    NativeSample("configurarAlarme", R.string.native_alarm, listOf(
        Field("hora", R.string.native_hour, 0..23), Field("minuto", R.string.native_minute, 0..59),
    )),
    NativeSample("configurarTemporizador", R.string.native_timer, listOf(Field("segundos", R.string.native_seconds, 1..86400))),
    NativeSample("ajustarVolume", R.string.native_volume, listOf(Field("percentual", R.string.native_percent, 0..100))),
    NativeSample("consultarBateria", R.string.native_battery),
    NativeSample("ativarSilencioso", R.string.native_silent),
    NativeSample("consultarArmazenamento", R.string.native_storage),
    NativeSample("abrirConfiguracao", R.string.native_settings, listOf(Field("tela", R.string.native_settings_choices))),
    NativeSample("verificarAtualizacoes", R.string.native_updates),
)

@Composable
internal fun NativeSkills(state: ChatState, onTest: (ToolCall, String) -> Unit, onStopReading: () -> Unit) {
    val context = LocalContext.current
    val contactsGranted = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val callsGranted = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    val policyGranted = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    JarvisPanel {
        Text(stringResource(R.string.native_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.native_intro), color = Steel)
        Text(stringResource(if (state.hasModel) R.string.native_model_available else R.string.native_model_unavailable), color = Steel)
        state.toolResult?.let { Text(stringResource(R.string.tool_receipt, it.message), color = Cyan) }
        if (state.voice.phase == VoicePhase.Speaking) {
            TextButton(onClick = onStopReading) { Text(stringResource(R.string.speech_stop)) }
        }
        SpeechStatus(state.voice)
        samples.forEach { sample ->
            val permissionNeeded = when (sample.name) {
                "consultarContato", "discarContato", "salvarApelidoContato" -> !contactsGranted
                "ligacaoDiretaContato" -> !contactsGranted || !callsGranted
                "ativarSilencioso" -> !policyGranted
                else -> false
            }
            NativeTestRow(sample, state.busy, permissionNeeded, onTest)
        }
    }
}

@Composable
private fun NativeTestRow(sample: NativeSample, busy: Boolean, permissionNeeded: Boolean, onTest: (ToolCall, String) -> Unit) {
    // Contact names and aliases stay in composition memory and are excluded from saved state.
    var first by remember(sample.name) { mutableStateOf("") }
    var second by remember(sample.name) { mutableStateOf("") }
    val values = listOf(first, second)
    val label = stringResource(sample.title)
    val parsed = sample.fields.mapIndexed { index, field ->
        val value = values[index].trim()
        if (field.range == null) value.takeIf(String::isNotBlank)?.let { ToolValue.Text(it) }
        else value.toIntOrNull()?.takeIf { it in field.range }?.let { ToolValue.Integer(it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Cyan, style = MaterialTheme.typography.titleSmall)
        Text(stringResource(if (permissionNeeded) R.string.native_requires_permission else R.string.native_local), color = Steel)
        sample.fields.forEachIndexed { index, field ->
            OutlinedTextField(
                value = values[index], onValueChange = { text ->
                    val value = text.take(80)
                    if (index == 0) first = value else second = value
                },
                label = { Text(stringResource(field.label)) }, modifier = Modifier.fillMaxWidth(),
                enabled = !busy, singleLine = true,
            )
        }
        TextButton(enabled = !busy && parsed.none { it == null }, onClick = {
            val parameters = sample.fields.mapIndexed { index, field -> field.key to requireNotNull(parsed[index]) }.toMap()
            onTest(ToolCall(sample.name, parameters), label)
        }) { Text(stringResource(R.string.native_test, label)) }
    }
}
