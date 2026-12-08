package br.com.jarvis.tool

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import br.com.jarvis.memory.AssistantMemory
import br.com.jarvis.memory.MemoryException
import br.com.jarvis.memory.MemoryFailure
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

class AndroidTools(
    context: Context,
    private val memory: AssistantMemory,
    private val onVoiceAppOpened: (String) -> Unit = {},
) {
    private val app = context.applicationContext
    private val clock get() = Clock.systemDefaultZone()
    private val locale = Locale.forLanguageTag("pt-BR")
    private val key = ToolParameter.Text("Chave da memória, por exemplo nome", 64, Regex("[\\p{L}0-9 _-]+"))

    fun permissions() = PermissionManager { permission ->
        when (permission) {
            ToolPermission.AudioSettings ->
                app.checkSelfPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS) == PackageManager.PERMISSION_GRANTED
            ToolPermission.Notifications ->
                (Build.VERSION.SDK_INT < 33 ||
                    app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                    app.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
            ToolPermission.Contacts -> app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
            ToolPermission.DirectCall -> app.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            ToolPermission.SilentPolicy -> app.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        }
    }

    fun registry(extra: List<ToolDefinition> = emptyList()) = ToolRegistry(listOf(
        ToolDefinition("consultarHora", "Hora local atual", parallelSafe = true) {
            val time = LocalTime.now(clock).format(DateTimeFormatter.ofPattern("HH:mm", locale))
            ToolResult.success("Hora local: $time (${clock.zone.id}).")
        },
        ToolDefinition("consultarData", "Data local de hoje", parallelSafe = true) {
            val date = LocalDate.now(clock).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
            ToolResult.success("Data local: $date.")
        },
        ToolDefinition("abrirAplicativo", "Abre um app instalado pelo nome exibido",
            mapOf("nome" to ToolParameter.Text("Nome do aplicativo", 80)),
            needsConfirmation = true, directWhenExplicit = true, execute = ::openApp),
        ToolDefinition("irParaCasa", "Abre a navegação para o endereço de casa salvo no JARVIS",
            needsConfirmation = true, localOnly = true, privateTurn = true,
            directWhenExplicit = true, execute = { navigateHome() }),
        ToolDefinition("consultarBateria", "Percentual atual da bateria", parallelSafe = true, execute = { readBattery() }),
        ToolDefinition("consultarArmazenamento", "Espaço disponível no armazenamento interno", parallelSafe = true, execute = { readStorage() }),
        ToolDefinition("ajustarVolume", "Ajusta o volume de mídia",
            mapOf("percentual" to ToolParameter.Integer("Intensidade de 0 a 100", 0..100)),
            setOf(ToolPermission.AudioSettings), needsConfirmation = true, execute = ::setVolume),
        ToolDefinition("consultarMemoria", "Consulta uma informação pessoal salva no JARVIS",
            mapOf("chave" to key), needsConfirmation = true, privateTurn = true, execute = ::findMemory),
        ToolDefinition("salvarMemoria", "Guarda uma informação pessoal local em uma chave nova",
            mapOf("chave" to key, "valor" to ToolParameter.Text("Informação para guardar", 240)),
            needsConfirmation = true, privateTurn = true, execute = ::saveMemory),
        ToolDefinition("criarLembrete", "Agenda uma notificação local de horário aproximado",
            mapOf(
                "titulo" to ToolParameter.Text("Texto do lembrete", 100),
                "quando" to ToolParameter.Text("Hora local AAAA-MM-DDTHH:mm ou +N para daqui a N minutos", 16,
                    Regex("(?:[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}|\\+[1-9][0-9]{0,4})")),
            ), setOf(ToolPermission.Notifications), needsConfirmation = true, execute = ::scheduleReminder),
    ) + extra)

    private suspend fun openApp(call: ToolCall): ToolResult {
        val name = call.text("nome").trim()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val requestedName = normalizeCommand(name)
        val matches = app.packageManager.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.packageName != app.packageName &&
                (normalizeCommand(it.loadLabel(app.packageManager).toString()) == normalizeCommand(name) ||
                    it.activityInfo.packageName.equals(name, ignoreCase = true) ||
                    (requestedName in setOf("maps", "google maps", "meu maps") && it.activityInfo.packageName == mapsPackage)) }
            .groupBy { it.activityInfo.packageName }
        val match = matches.values.singleOrNull()?.firstOrNull()
            ?: return ToolResult(ToolStatus.Unavailable, "Nenhum aplicativo único corresponde ao nome informado.")
        val announcement = "Abrindo ${match.loadLabel(app.packageManager)}."
        announceAppLaunch(announcement)
        if (app.getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            return ToolResult(ToolStatus.Unavailable, "Desbloqueie o aparelho para abrir o aplicativo.")
        }
        return try {
            app.startActivity(Intent(launcher).setComponent(ComponentName(match.activityInfo.packageName, match.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (kotlin.coroutines.coroutineContext[AppLaunchAnnouncement] != null) {
                onVoiceAppOpened(match.activityInfo.packageName)
            }
            ToolResult.success(announcement, reportVerbatim = true)
        } catch (_: ActivityNotFoundException) {
            ToolResult(ToolStatus.Unavailable, "O aplicativo não está mais disponível para abertura.")
        }
    }

    private suspend fun navigateHome(): ToolResult {
        val address = memory.find("casa")?.takeIf { it.isNotBlank() } ?: return ToolResult(
            ToolStatus.Unavailable,
            "Cadastre seu endereço dizendo «salve o endereço de casa como», seguido do endereço completo.",
        )
        if (app.getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            return ToolResult(ToolStatus.Unavailable, "Desbloqueie o aparelho para iniciar a navegação.")
        }
        return try {
            announceAppLaunch("Abrindo a rota para casa.")
            val destination = Uri.parse("google.navigation:q=" + Uri.encode(address))
            app.startActivity(Intent(Intent.ACTION_VIEW, destination).setPackage(mapsPackage)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ToolResult.success("Rota para casa encaminhada ao Google Maps.", reportVerbatim = true)
        } catch (_: ActivityNotFoundException) {
            ToolResult(ToolStatus.Unavailable, "O Google Maps não está disponível neste aparelho.")
        }
    }

    private companion object {
        const val mapsPackage = GOOGLE_MAPS_PACKAGE
    }

    private fun readBattery(): ToolResult {
        val percent = app.getSystemService(BatteryManager::class.java)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (percent in 0..100) ToolResult.success("Bateria: $percent%.")
        else ToolResult(ToolStatus.Unavailable, "O Android não informou o percentual da bateria.")
    }

    private fun readStorage(): ToolResult {
        val directory = app.filesDir
        val total = directory.totalSpace
        if (total <= 0) return ToolResult(ToolStatus.Unavailable, "O espaço de armazenamento não foi informado.")
        val gib = 1_073_741_824.0
        return ToolResult.success(String.format(locale, "Armazenamento interno: %.2f GiB disponíveis de %.2f GiB.",
            directory.usableSpace / gib, total / gib))
    }

    private fun setVolume(call: ToolCall): ToolResult {
        val audio = app.getSystemService(AudioManager::class.java)
        if (audio.isVolumeFixed) return ToolResult(ToolStatus.Unavailable, "O dispositivo usa volume fixo.")
        val stream = AudioManager.STREAM_MUSIC
        val min = audio.getStreamMinVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        if (max <= min) return ToolResult(ToolStatus.Unavailable, "O Android não informou uma faixa de volume ajustável.")
        val requested = min + ((max - min) * call.integer("percentual") / 100.0).roundToInt()
        audio.setStreamVolume(stream, requested, AudioManager.FLAG_SHOW_UI)
        val actual = ((audio.getStreamVolume(stream) - min) * 100.0 / (max - min)).roundToInt()
        return ToolResult.success("Volume de mídia informado pelo Android: $actual%.")
    }

    private suspend fun findMemory(call: ToolCall): ToolResult {
        val value = memory.find(call.text("chave").trim().lowercase(Locale.ROOT))
            ?: return ToolResult(ToolStatus.Unavailable, "Nenhuma memória encontrada com essa chave.")
        return ToolResult.success("Valor da memória: $value")
    }

    private suspend fun saveMemory(call: ToolCall): ToolResult {
        val saved = try {
            memory.save(call.text("chave").trim().lowercase(Locale.ROOT), call.text("valor"))
        } catch (error: MemoryException) {
            if (error.reason != MemoryFailure.Credential) throw error
            return ToolResult(ToolStatus.InvalidCall, "Credenciais não podem ser salvas nas memórias.")
        }
        return if (saved) ToolResult.success("Memória salva no aparelho.")
        else ToolResult(ToolStatus.Unavailable, "A chave já existe. A memória anterior continua salva.")
    }

    private fun scheduleReminder(call: ToolCall) =
        LocalReminders.schedule(app, clock, call.text("quando"), call.text("titulo"))
}

const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
