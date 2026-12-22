package br.com.jarvis.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.com.jarvis.R
import br.com.jarvis.tool.ToolApproval
import br.com.jarvis.tool.ToolPermission
import br.com.jarvis.tool.ToolValue

@Composable
internal fun ToolApprovalDialog(approval: ToolApproval, onDecision: (ToolApproval, Boolean) -> Unit,
                                cancelVoice: @Composable () -> Unit) {
    val context = LocalContext.current
    val permissions = buildList {
        if (Build.VERSION.SDK_INT >= 33 && ToolPermission.Notifications in approval.permissions) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ToolPermission.Contacts in approval.permissions) add(Manifest.permission.READ_CONTACTS)
        if (ToolPermission.DirectCall in approval.permissions) add(Manifest.permission.CALL_PHONE)
    }
    fun missingPermissions() = permissions.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    var missing by remember(approval) { mutableStateOf(missingPermissions()) }
    val hasPolicy = ToolPermission.SilentPolicy !in approval.permissions ||
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    val requestPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        missing = missingPermissions()
    }
    var settingsUnavailable by remember(approval) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onDecision(approval, false) },
        title = { Text(stringResource(R.string.tool_confirm_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cancelVoice()
                Text(approval.message ?: stringResource(approval.call.name.confirmLabel))
                if (approval.message == null) approval.call.parameters.forEach { (name, value) ->
                    val text = when (value) {
                        is ToolValue.Integer -> value.value.toString()
                        is ToolValue.Text -> value.value
                    }
                    Text(stringResource(R.string.tool_argument, name, text))
                }
                if (missing.isNotEmpty()) {
                    if (Manifest.permission.READ_CONTACTS in missing) Text(stringResource(R.string.native_contacts_permission))
                    if (Manifest.permission.CALL_PHONE in missing) Text(stringResource(R.string.native_call_permission))
                    if (Manifest.permission.POST_NOTIFICATIONS in missing) Text(stringResource(R.string.tool_notification_needed))
                    TextButton(onClick = { requestPermissions.launch(missing.toTypedArray()) }) {
                        Text(stringResource(R.string.native_permission_grant))
                    }
                }
                if (!hasPolicy) {
                    Text(stringResource(R.string.native_policy_needed))
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                            onDecision(approval, false)
                        } catch (_: ActivityNotFoundException) {
                            settingsUnavailable = true
                        }
                    }) {
                        Text(stringResource(R.string.native_policy_open))
                    }
                    if (settingsUnavailable) Text(stringResource(R.string.native_policy_unavailable))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onDecision(approval, true) }, enabled = missing.isEmpty() && hasPolicy) {
                Text(stringResource(R.string.tool_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDecision(approval, false) }) { Text(stringResource(R.string.tool_decline)) }
        },
    )
}

private val String.confirmLabel: Int get() = when (this) {
    "modoScannerAmbiental", "iniciarVarredura", "abrirScannerVisual", "iniciarAnaliseAmbiente" -> br.com.jarvis.vision.R.string.vision_privacy
    "abrirAplicativo" -> R.string.tool_open
    "ajustarVolume" -> R.string.tool_volume
    "consultarMemoria" -> R.string.tool_read_memory
    "salvarMemoria" -> R.string.tool_save_memory
    "criarLembrete" -> R.string.tool_reminder
    "prepararComputador" -> R.string.org_pc_confirm
    "ligarComputador" -> R.string.smart_start
    "consultarEstadoTomada" -> R.string.smart_refresh
    "consultarConsumo" -> R.string.smart_consumption
    "listarDispositivos" -> R.string.smart_list
    "controlarDispositivo" -> R.string.smart_control
    "consultarPagina", "pesquisarInternet", "consultarClima", "consultarPrevisao", "consultarApi",
    "consultarDolar", "consultarEuro", "consultarCripto" -> R.string.internet_confirm
    "consultarContato", "discarContato" -> R.string.native_confirm_contact
    "ligacaoDiretaContato" -> R.string.native_confirm_direct
    "salvarApelidoContato", "removerApelidoContato" -> R.string.native_confirm_alias
    "configurarAlarme", "configurarTemporizador" -> R.string.native_confirm_clock
    "ativarSilencioso" -> R.string.native_confirm_silent
    else -> R.string.tool_confirm_title
}
