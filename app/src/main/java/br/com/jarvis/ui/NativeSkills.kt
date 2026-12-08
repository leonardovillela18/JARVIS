package br.com.jarvis.ui

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    val resultPosition = remember { BringIntoViewRequester() }
    val context = LocalContext.current
    var contactsGranted by remember { mutableStateOf(
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED,
    ) }
    val requestContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        contactsGranted = it
    }
    val callsGranted = context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    val policyGranted = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    if (state.toolResult != null || state.voice.phase == VoicePhase.Speaking || state.voice.speechFailure != null) {
        Box(Modifier.fillMaxWidth().bringIntoViewRequester(resultPosition)) {
            JarvisPanel {
                state.toolResult?.let { Text(stringResource(R.string.tool_receipt, it.message), color = MaterialTheme.colorScheme.primary) }
                if (state.voice.phase == VoicePhase.Speaking) {
                    TextButton(onClick = onStopReading) { Text(stringResource(R.string.speech_stop)) }
                }
                SpeechStatus(state.voice)
            }
        }
        LaunchedEffect(state.toolResult) { if (state.toolResult != null) resultPosition.bringIntoView() }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val columns = when {
            fontScale >= 1.4f -> 1
            maxWidth >= 570.dp -> 3
            maxWidth >= 300.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            samples.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { sample ->
                        SkillCard(sample, Modifier.weight(1f).fillMaxHeight()) { selectedName = sample.name }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    val sample = samples.firstOrNull { it.name == selectedName } ?: return
    val permissionNeeded = when (sample.name) {
        "consultarContato", "discarContato", "salvarApelidoContato" -> !contactsGranted
        "ligacaoDiretaContato" -> !contactsGranted || !callsGranted
        "ativarSilencioso" -> !policyGranted
        else -> false
    }
    AlertDialog(
        onDismissRequest = { selectedName = null },
        icon = { SkillBadge(sample) },
        title = { Text(stringResource(sample.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.native_say, stringResource(sample.example)))
                if (!contactsGranted && sample.name in contactSkills) {
                    TextButton(enabled = !state.busy, onClick = { requestContacts.launch(Manifest.permission.READ_CONTACTS) }) {
                        Text(stringResource(R.string.native_grant_contacts))
                    }
                }
                NativeTestRow(sample, state.busy, permissionNeeded) { call, label ->
                    selectedName = null
                    onTest(call, label)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { selectedName = null }) { Text(stringResource(R.string.native_close)) }
        },
    )
}

@Composable
private fun SkillCard(sample: NativeSample, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer, contentColor = colors.onSurface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                SkillBadge(sample)
                Text("↗", Modifier.clearAndSetSemantics {}, color = colors.primary,
                    style = MaterialTheme.typography.titleMedium)
            }
            Text(stringResource(sample.title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.native_say, stringResource(sample.example)),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SkillBadge(sample: NativeSample) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(46.dp).background(colors.primaryContainer, RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center,
    ) {
        SkillGlyph(skillGlyphFor(sample.name), colors.primary, Modifier.size(25.dp))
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
