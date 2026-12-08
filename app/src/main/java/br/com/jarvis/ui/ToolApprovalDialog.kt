package br.com.jarvis.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
internal fun ToolApprovalDialog(approval: ToolApproval, onDecision: (ToolApproval, Boolean) -> Unit) {
    val context = LocalContext.current
    val needsNotifications = Build.VERSION.SDK_INT >= 33 && ToolPermission.Notifications in approval.permissions
    var canNotify by remember(approval) {
        mutableStateOf(!needsNotifications ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canNotify = it
    }
    AlertDialog(
        onDismissRequest = { onDecision(approval, false) },
        title = { Text(stringResource(R.string.tool_confirm_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(approval.call.name.confirmLabel))
                approval.call.parameters.forEach { (name, value) ->
                    val text = when (value) {
                        is ToolValue.Integer -> value.value.toString()
                        is ToolValue.Text -> value.value
                    }
                    Text(stringResource(R.string.tool_argument, name, text))
                }
                if (!canNotify) {
                    Text(stringResource(R.string.tool_notification_needed))
                    TextButton(onClick = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text(stringResource(R.string.tool_notification_grant))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onDecision(approval, true) }, enabled = canNotify) {
                Text(stringResource(R.string.tool_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDecision(approval, false) }) { Text(stringResource(R.string.tool_decline)) }
        },
    )
}

private val String.confirmLabel: Int get() = when (this) {
    "abrirAplicativo" -> R.string.tool_open
    "ajustarVolume" -> R.string.tool_volume
    "consultarMemoria" -> R.string.tool_read_memory
    "salvarMemoria" -> R.string.tool_save_memory
    "criarLembrete" -> R.string.tool_reminder
    "ligarComputador" -> R.string.smart_start
    "consultarEstadoTomada" -> R.string.smart_refresh
    "consultarConsumo" -> R.string.smart_consumption
    "listarDispositivos" -> R.string.smart_list
    "controlarDispositivo" -> R.string.smart_control
    "consultarPagina", "pesquisarInternet", "consultarClima", "consultarApi" -> R.string.internet_confirm
    else -> R.string.tool_confirm_title
}
