package br.com.jarvis

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.net.*
import android.net.wifi.WifiManager
import android.os.*
import android.provider.Settings
import android.text.format.Formatter
import android.view.KeyEvent
import br.com.jarvis.tool.*
import kotlinx.coroutines.flow.MutableStateFlow

internal class PhoneTools(private val app: Context) {
    val brightness = MutableStateFlow<Float?>(null)
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private val keys = mapOf("pause a musica" to KeyEvent.KEYCODE_MEDIA_PAUSE,
        "retome a musica" to KeyEvent.KEYCODE_MEDIA_PLAY, "proxima musica" to KeyEvent.KEYCODE_MEDIA_NEXT,
        "musica anterior" to KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    private val queries = setOf("temperatura da bateria", "estado de carregamento", "tipo de conexao",
        "informacoes do wi-fi", "armazenamento detalhado", "informacoes do aparelho", "qual musica esta tocando")
    private val settings = mapOf("abra o brilho" to Settings.ACTION_DISPLAY_SETTINGS,
        "abra as configuracoes de notificacoes" to Settings.ACTION_APP_NOTIFICATION_SETTINGS,
        "abra as configuracoes de localizacao" to Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    fun command(text: String): ToolCall? {
        val key = text.removePrefix("qual a ").removePrefix("qual o ").removePrefix("consulte a ")
            .removePrefix("consulte ").removePrefix("me diga a ").replace("wifi", "wi-fi")
        val tool = when {
            key in queries -> "lerCelular"
            key in keys || key in settings || Regex("ajuste o brilho (para|em) [0-9]{1,3}%").matches(key) -> "controlarCelular"
            else -> return null
        }
        return ToolCall(tool, mapOf("pedido" to ToolValue.Text(key)))
    }

    fun definitions() = listOf(
        ToolDefinition("lerCelular", "Consulta local do aparelho", mapOf("pedido" to ToolParameter.Text("Consulta", 80)),
            localOnly = true, privateTurn = true) { read(it.text("pedido")) },
        ToolDefinition("controlarCelular", "Brilho, mídia ou configurações", mapOf("pedido" to ToolParameter.Text("Comando", 80)),
            localOnly = true, privateTurn = true, needsConfirmation = true) { control(it.text("pedido")) },
        ToolDefinition("abrirDestino", "Abrir rota ou site salvo", mapOf("tipo" to ToolParameter.Text("Tipo", 10),
            "destino" to ToolParameter.Text("Destino", 500)), localOnly = true, privateTurn = true, needsConfirmation = true) {
            val value = it.text("destino")
            val maps = it.text("tipo") == "rota"
            val uri = if (maps) Uri.parse("google.navigation:q=" + Uri.encode(value)) else Uri.parse(value)
            if (!maps && (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null))
                return@ToolDefinition ToolResult(ToolStatus.InvalidCall, "Use um site HTTPS válido.")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            if (maps) intent.setPackage(GOOGLE_MAPS_PACKAGE)
            open(intent)
        },
    )

    private fun open(intent: Intent): ToolResult {
        if (intent.resolveActivity(app.packageManager) == null && intent.`package` != null)
            return ToolResult(ToolStatus.Unavailable, "Aplicativo não encontrado.")
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return ToolResult.success("Abertura solicitada ao Android.")
    }

    private fun control(key: String): ToolResult {
        settings[key]?.let {
            return open(Intent(it).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName))
        }
        keys[key]?.let { code ->
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            return ToolResult.success("Comando enviado ao reprodutor ativo.")
        }
        val value = key.substringAfterLast(" ").removeSuffix("%").toIntOrNull()
        if (value == null || value !in 0..100) return ToolResult(ToolStatus.InvalidCall, "Escolha de 0 a 100%.")
        brightness.value = value.coerceAtLeast(1) / 100f
        return ToolResult.success("Brilho do JARVIS ajustado. Para o sistema, diga “abra o brilho”.")
    }

    @Suppress("DEPRECATION")
    private fun read(key: String): ToolResult {
        val message = when (key) {
            "temperatura da bateria", "estado de carregamento" -> {
                val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                if (key.startsWith("temperatura")) {
                    val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                    if (temp == null || temp == Int.MIN_VALUE) null else "Bateria a ${temp / 10.0} °C."
                } else when (battery?.getIntExtra(BatteryManager.EXTRA_STATUS, 0)) {
                    BatteryManager.BATTERY_STATUS_FULL -> "Bateria cheia."
                    BatteryManager.BATTERY_STATUS_CHARGING -> "Carregando."
                    BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Sem carregar."
                    else -> null
                }
            }
            "tipo de conexao", "informacoes do wi-fi" -> {
                val cm = app.getSystemService(ConnectivityManager::class.java)
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                when {
                    caps == null -> "Sem conexão ativa."
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN ativa."
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                        val wifi = app.getSystemService(WifiManager::class.java).connectionInfo
                        "Wi-Fi · ${wifi.linkSpeed} Mbps · ${wifi.rssi} dBm"
                    }
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados móveis."
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet."
                    else -> "Outro tipo de conexão."
                }
            }
            "armazenamento detalhado" -> {
                val stat = StatFs(app.filesDir.path)
                fun size(v: Long) = Formatter.formatFileSize(app, v)
                "Total ${size(stat.totalBytes)}, ocupado ${size(stat.totalBytes - stat.freeBytes)}, disponível ${size(stat.availableBytes)}."
            }
            "informacoes do aparelho" -> "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT}."
            "qual musica esta tocando" -> try {
                app.getSystemService(MediaSessionManager::class.java).getActiveSessions(null)
                    .firstOrNull()?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            } catch (_: SecurityException) {
                if (audio.isMusicActive) "Há reprodução ativa. O Android restringiu o título." else "Sem música ativa."
            }
            else -> null
        }
        return message?.let { ToolResult.success(it) } ?: ToolResult(ToolStatus.Unavailable, "Informação indisponível.")
    }
}
