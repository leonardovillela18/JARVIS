package br.com.jarvis.tool

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.Contacts
import android.provider.MediaStore
import android.provider.Settings
import br.com.jarvis.memory.MemoryEngine
import br.com.jarvis.memory.MemoryKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class AndroidNativeTools(
    context: Context,
    private val memory: MemoryEngine,
    private val isForeground: () -> Boolean,
    private val checkUpdates: suspend () -> ToolResult,
) {
    private val app = context.applicationContext
    private val contactName = mapOf("nome" to ToolParameter.Text("Nome do contato", 80))
    private val aliasParameter = ToolParameter.Text("Apelido do contato", 80)

    var alternatives: (List<String>) -> Unit = {}
    fun definitions() = listOf(
        ToolDefinition("ligarLanterna", "Liga a lanterna", localOnly = true) { torch(true) },
        ToolDefinition("desligarLanterna", "Desliga a lanterna", localOnly = true) { torch(false) },
        ToolDefinition("estadoLanterna", "Consulta a lanterna", localOnly = true) { torch(null) },
        ToolDefinition("consultarContato", "Busca um contato pelo nome", contactName, setOf(ToolPermission.Contacts),
            needsConfirmation = true, localOnly = true, privateTurn = true) { call ->
            when (val contact = find(call.text("nome"))) {
                is ContactSearch.Found -> ToolResult.success("Encontrei " + contact.name + " na agenda, senhor.")
                is ContactSearch.Unresolved -> unavailable(contact.message)
            }
        },
        dialDefinition(direct = false),
        dialDefinition(direct = true),
        ToolDefinition("salvarApelidoContato", "Associa um apelido a um contato",
            contactName + ("apelido" to aliasParameter), setOf(ToolPermission.Contacts),
            needsConfirmation = true, localOnly = true, privateTurn = true, execute = ::saveAlias),
        ToolDefinition("removerApelidoContato", "Remove um apelido",
            mapOf("apelido" to aliasParameter), needsConfirmation = true, localOnly = true, privateTurn = true) { call ->
            val saved = alias(call.text("apelido")) ?: return@ToolDefinition unavailable("Apelido não encontrado.")
            memory.deleteMemory(saved.id)
            ToolResult.success("Apelido removido, senhor.")
        },
        ToolDefinition("abrirDiscador", "Abre o discador", localOnly = true) {
            launch(Intent(Intent.ACTION_DIAL), "Abrindo o discador.")
        },
        ToolDefinition("abrirCamera", "Abre a câmera", localOnly = true) {
            launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Abrindo a câmera.")
        },
        ToolDefinition("configurarAlarme", "Solicita um alarme ao Relógio",
            mapOf("hora" to ToolParameter.Integer("Hora", 0..23), "minuto" to ToolParameter.Integer("Minuto", 0..59)),
            needsConfirmation = true, localOnly = true) { call ->
            launch(Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, call.integer("hora"))
                .putExtra(AlarmClock.EXTRA_MINUTES, call.integer("minuto"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false),
                "Solicitação de alarme enviada ao Relógio. Confira no aplicativo do Android.")
        },
        ToolDefinition("configurarTemporizador", "Solicita um temporizador ao Relógio",
            mapOf("segundos" to ToolParameter.Integer("Duração", 1..86400)), needsConfirmation = true, localOnly = true) {
            launch(Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, it.integer("segundos"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false),
                "Solicitação de temporizador enviada ao Relógio. Confira no aplicativo do Android.")
        },
        ToolDefinition("ativarSilencioso", "Ativa o modo silencioso",
            permissions = setOf(ToolPermission.AudioSettings, ToolPermission.SilentPolicy), needsConfirmation = true,
            localOnly = true) {
            val audio = app.getSystemService(AudioManager::class.java)
            audio.ringerMode = AudioManager.RINGER_MODE_SILENT
            if (audio.ringerMode == AudioManager.RINGER_MODE_SILENT) ToolResult.success("Modo silencioso ativado, senhor.")
            else unavailable("O Android não ativou o modo silencioso.")
        },
        ToolDefinition("abrirConfiguracao", "Abre uma tela de configurações",
            mapOf("tela" to ToolParameter.Text("Tela autorizada", 20)), localOnly = true) {
            val action = settings[normalizeCommand(it.text("tela")).replace("-", "")]
                ?: return@ToolDefinition unavailable("Tela de configurações não reconhecida.")
            launch(Intent(action), "Abrindo as configurações do Android.")
        },
        ToolDefinition("verificarAtualizacoes", "Consulta o canal OTA do JARVIS", timeoutMillis = 60_000, localOnly = true) {
            checkUpdates()
        },
    )

    private fun dialDefinition(direct: Boolean) = ToolDefinition(
        if (direct) "ligacaoDiretaContato" else "discarContato", "Prepara uma ligação para um contato",
        contactName, if (direct) setOf(ToolPermission.Contacts, ToolPermission.DirectCall) else setOf(ToolPermission.Contacts),
        needsConfirmation = true, localOnly = true, privateTurn = true,
        prepare = { call ->
            when (val contact = find(call.text("nome"))) {
                is ContactSearch.Unresolved -> {
                    if (!direct && contact.names.size > 1) alternatives(contact.names)
                    ToolPreparation.Rejected(unavailable(contact.message))
                }
                is ContactSearch.Found -> {
                    val number = contact.numbers.singleOrNull()
                    if (number == null) ToolPreparation.Rejected(unavailable(
                        if (contact.numbers.isEmpty()) "O contato não tem um telefone compatível para discagem."
                        else "O contato tem vários telefones. Diga o nome seguido de celular, casa ou trabalho, ou escolha na agenda.",
                    )) else ToolPreparation.Ready(
                        "Encontrei " + contact.name + " (final " + number.takeLast(4) + "). " +
                            if (direct) "Deseja iniciar a ligação direta agora?" else "Deseja abrir o discador para confirmar a ligação?",
                    ) {
                        val latest = find(call.text("nome")) as? ContactSearch.Found
                        if (latest?.id != contact.id || latest.numbers.singleOrNull() != number) {
                            return@Ready unavailable("O contato mudou desde a confirmação. Repita o comando.")
                        }
                        val uri = Uri.fromParts("tel", number, null)
                        launch(Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri),
                            if (direct) "Solicitação de ligação enviada ao Android, senhor."
                            else "Número enviado ao discador. Confirme a ligação na tela do telefone, senhor.")
                    }
                }
            }
        },
    ) { unavailable("Nenhuma ligação foi preparada.") }

    private suspend fun saveAlias(call: ToolCall): ToolResult {
        val nickname = normalizeCommand(call.text("apelido"))
        val match = find(call.text("nome"), useAlias = false, allowFirstName = false)
        if (match !is ContactSearch.Found) return unavailable((match as ContactSearch.Unresolved).message)
        val old = alias(nickname)
        memory.saveMemory(old?.id, MemoryKind.Preference, "$aliasPrefix$nickname", match.name, recall = false)
        return ToolResult.success("Apelido salvo, senhor.")
    }

    private suspend fun alias(name: String) = memory.observe(MemoryKind.Preference, 200).first()
        .firstOrNull { it.title == aliasPrefix + normalizeCommand(name) && !it.recall }

    private suspend fun find(
        name: String,
        useAlias: Boolean = true,
        allowFirstName: Boolean = true,
    ): ContactSearch = withContext(Dispatchers.IO) {
        val normalized = normalizeCommand(name)
        val kind = phoneLabels[normalized.substringAfterLast(' ')]?.takeIf { ' ' in normalized && useAlias }
        val shortened = normalized.substringBeforeLast(' ')
        val fullAlias = if (useAlias) alias(normalized)?.text?.let(::normalizeCommand) else null
        val shortAlias = if (kind != null) alias(shortened)?.text?.let(::normalizeCommand) else null
        val exact = mutableListOf<ContactSearch.Found>()
        val partial = mutableListOf<ContactSearch.Found>()
        val contacts = app.contentResolver.query(Contacts.CONTENT_URI,
            arrayOf(Contacts._ID, Contacts.DISPLAY_NAME), null, null, null)
            ?: return@withContext ContactSearch.Unresolved("O Android não disponibilizou a agenda.")
        contacts.use { cursor ->
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val displayName = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                val normalizedContact = normalizeCommand(displayName)
                val item = ContactSearch.Found(cursor.getLong(0), displayName)
                if (nameMatches(normalizedContact, fullAlias ?: normalized, allowFirstName && fullAlias == null)) {
                    exact.add(item)
                }
                if (kind != null && nameMatches(normalizedContact, shortAlias ?: shortened, shortAlias == null)) {
                    partial.add(item)
                }
            }
        }
        val matches = exact.ifEmpty { partial }
        when (matches.size) {
            0 -> ContactSearch.Unresolved("Contato não encontrado. Diga o nome salvo na agenda ou cadastre um apelido.")
            1 -> {
                val match = matches.single()
                val label = if (exact.isEmpty()) kind else null
                val numbers = linkedSetOf<String>()
                app.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.NUMBER, Phone.TYPE),
                    Phone.CONTACT_ID + " = ?", arrayOf(match.id.toString()), null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        currentCoroutineContext().ensureActive()
                        if (label != null && cursor.getInt(1) != label) continue
                        val number = cursor.getString(0)?.replace(phoneSeparators, "")
                        if (number != null && phoneNumber.matches(number)) numbers.add(number)
                    }
                }
                match.copy(numbers = numbers)
            }
            else -> {
                val names = matches.map { it.name }.distinct().take(4)
                ContactSearch.Unresolved(if (names.size == 1)
                    "Há contatos duplicados com o mesmo nome. Diferencie os nomes na agenda antes de tentar de novo."
                else "Encontrei mais de um contato: " + names.joinToString(", ") + ". Repita o comando com o nome completo.", names)
            }
        }
    }

    private fun nameMatches(contact: String, requested: String, firstName: Boolean): Boolean =
        contact == requested || firstName && ' ' !in requested && contact.substringBefore(' ') == requested

    private suspend fun torch(requested: Boolean?): ToolResult = withContext(Dispatchers.Main.immediate) {
        val camera = app.getSystemService(CameraManager::class.java)
        val candidates = camera.cameraIdList.map { it to camera.getCameraCharacteristics(it) }
            .filter { it.second.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        val id = candidates.firstOrNull { it.second.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
            ?.first ?: candidates.firstOrNull()?.first ?: return@withContext unavailable("O aparelho não informou uma lanterna.")
        val initial = CompletableDeferred<Boolean?>()
        val changed = CompletableDeferred<Boolean?>()
        var waitingForChange = false
        val callback = object : CameraManager.TorchCallback() {
            private fun receive(cameraId: String, enabled: Boolean?) {
                if (cameraId != id) return
                if (!waitingForChange) initial.complete(enabled)
                else if (enabled == requested || enabled == null) changed.complete(enabled)
            }
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) = receive(cameraId, enabled)
            override fun onTorchModeUnavailable(cameraId: String) = receive(cameraId, null)
        }
        camera.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
        try {
            val current = initial.await() ?: return@withContext unavailable("A lanterna está indisponível no momento.")
            if (requested == null || current == requested) return@withContext torchResult(current)
            if (!isForeground() || locked()) return@withContext unavailable("Mantenha o JARVIS aberto e o aparelho desbloqueado.")
            waitingForChange = true
            camera.setTorchMode(id, requested)
            val state = changed.await() ?: return@withContext unavailable("A lanterna ficou indisponível antes da confirmação.")
            torchResult(state)
        } catch (_: CameraAccessException) {
            unavailable("O Android não permitiu acessar a lanterna. Ela pode estar em uso.")
        } finally {
            camera.unregisterTorchCallback(callback)
        }
    }

    private fun torchResult(on: Boolean) = ToolResult.success(
        if (on) "Lanterna ativada, senhor." else "Lanterna desativada, senhor.",
    )

    private fun launch(intent: Intent, success: String): ToolResult {
        if (!isForeground() || locked()) return unavailable("Mantenha o JARVIS aberto e o aparelho desbloqueado.")
        return try {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ToolResult.success(success)
        } catch (_: ActivityNotFoundException) {
            unavailable("Nenhum aplicativo do Android atende a esta ação.")
        }
    }

    private fun locked() = app.getSystemService(KeyguardManager::class.java).isDeviceLocked

    private fun unavailable(message: String) = ToolResult(ToolStatus.Unavailable, message)

    private sealed interface ContactSearch {
        data class Found(val id: Long, val name: String, val numbers: Set<String> = emptySet()) : ContactSearch
        data class Unresolved(val message: String, val names: List<String> = emptyList()) : ContactSearch
    }

    private companion object {
        const val aliasPrefix = "Apelido de contato: "
        val phoneLabels = mapOf("celular" to Phone.TYPE_MOBILE, "casa" to Phone.TYPE_HOME, "trabalho" to Phone.TYPE_WORK)
        val phoneSeparators = Regex("[() .\\-]")
        val phoneNumber = Regex("\\+?[0-9]{7,15}")
        val settings = mapOf(
            "wifi" to Settings.ACTION_WIFI_SETTINGS, "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "som" to Settings.ACTION_SOUND_SETTINGS, "tela" to Settings.ACTION_DISPLAY_SETTINGS,
            "bateria" to Settings.ACTION_BATTERY_SAVER_SETTINGS, "aplicativos" to Settings.ACTION_APPLICATION_SETTINGS,
        )
    }
}
