package br.com.jarvis.ui

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import br.com.jarvis.ChatState
import br.com.jarvis.VoicePhase
import br.com.jarvis.R
import br.com.jarvis.tool.ToolCall
import br.com.jarvis.tool.ToolValue

private data class Field(val key: String, val label: Int, val range: IntRange? = null)

private data class NativeSample(val name: String, val title: Int, val example: Int, val fields: List<Field> = emptyList())

private val contactField = Field("nome", R.string.native_contact_name)
private val aliasField = Field("apelido", R.string.native_alias_name)
private val samples = listOf(
    NativeSample("ligarLanterna", R.string.native_torch_on, R.string.example_ligar_lanterna),
    NativeSample("desligarLanterna", R.string.native_torch_off, R.string.example_desligar_lanterna),
    NativeSample("estadoLanterna", R.string.native_torch_state, R.string.example_estado_lanterna),
    NativeSample("consultarContato", R.string.native_contact_find, R.string.example_consultar_contato, listOf(contactField)),
    NativeSample("discarContato", R.string.native_contact_dial, R.string.example_discar_contato, listOf(contactField)),
    NativeSample("ligacaoDiretaContato", R.string.native_contact_direct, R.string.example_ligacao_direta_contato, listOf(contactField)),
    NativeSample("salvarApelidoContato", R.string.native_alias_save, R.string.example_salvar_apelido_contato, listOf(aliasField, contactField)),
    NativeSample("removerApelidoContato", R.string.native_alias_remove, R.string.example_remover_apelido_contato, listOf(aliasField)),
    NativeSample("abrirDiscador", R.string.native_open_dial, R.string.example_abrir_discador),
    NativeSample("abrirAplicativo", R.string.native_open_app, R.string.example_abrir_aplicativo, listOf(Field("nome", R.string.native_app_name))),
    NativeSample("abrirCamera", R.string.native_open_camera, R.string.example_abrir_camera),
    NativeSample("configurarAlarme", R.string.native_alarm, R.string.example_configurar_alarme, listOf(
        Field("hora", R.string.native_hour, 0..23), Field("minuto", R.string.native_minute, 0..59),
    )),
    NativeSample("configurarTemporizador", R.string.native_timer, R.string.example_configurar_temporizador, listOf(Field("segundos", R.string.native_seconds, 1..86400))),
    NativeSample("ajustarVolume", R.string.native_volume, R.string.example_ajustar_volume, listOf(Field("percentual", R.string.native_percent, 0..100))),
    NativeSample("consultarBateria", R.string.native_battery, R.string.example_consultar_bateria),
    NativeSample("ativarSilencioso", R.string.native_silent, R.string.example_ativar_silencioso),
    NativeSample("consultarArmazenamento", R.string.native_storage, R.string.example_consultar_armazenamento),
    NativeSample("abrirConfiguracao", R.string.native_settings, R.string.example_abrir_configuracao, listOf(Field("tela", R.string.native_settings_choices))),
    NativeSample("verificarAtualizacoes", R.string.native_updates, R.string.example_verificar_atualizacoes),
)

@Composable
internal fun NativeSkills(state: ChatState, onTest: (ToolCall, String) -> Unit, onStopReading: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var contactsGranted by remember { mutableStateOf(
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED,
    ) }
    val requestContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        contactsGranted = it
    }
    val callsGranted = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    val policyGranted = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    if (state.toolResult != null || state.voice.phase == VoicePhase.Speaking || state.voice.speechFailure != null) JarvisPanel {
        state.toolResult?.let { Text(stringResource(R.string.tool_receipt, it.message), color = MaterialTheme.colorScheme.primary) }
        if (state.voice.phase == VoicePhase.Speaking) {
            TextButton(onClick = onStopReading) { Text(stringResource(R.string.speech_stop)) }
        }
        SpeechStatus(state.voice)
    }
    samples.forEach { sample ->
        val open = expanded == sample.name
        val action = stringResource(if (open) R.string.native_collapse else R.string.native_expand)
        JarvisPanel {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = action) {
                    expanded = if (open) null else sample.name
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(sample.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.native_say, stringResource(sample.example)), color = Steel,
                        style = MaterialTheme.typography.bodyMedium)
                }
                Text(if (open) "−" else "+", Modifier.clearAndSetSemantics {},
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall)
            }
            if (!open) return@JarvisPanel
            val permissionNeeded = when (sample.name) {
                "consultarContato", "discarContato", "salvarApelidoContato" -> !contactsGranted
                "ligacaoDiretaContato" -> !contactsGranted || !callsGranted
                "ativarSilencioso" -> !policyGranted
                else -> false
            }
            if (!contactsGranted && sample.name in contactSkills) {
                TextButton(enabled = !state.busy, onClick = { requestContacts.launch(Manifest.permission.READ_CONTACTS) }) {
                    Text(stringResource(R.string.native_grant_contacts))
                }
            }
            NativeTestRow(sample, state.busy, permissionNeeded, onTest)
        }
    }
}

private val contactSkills = setOf("consultarContato", "discarContato", "ligacaoDiretaContato", "salvarApelidoContato")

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
        if (permissionNeeded) Text(stringResource(R.string.native_requires_permission), color = Steel)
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
