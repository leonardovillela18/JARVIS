package br.com.jarvis

import android.app.Application
import kotlinx.coroutines.flow.update
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import android.app.KeyguardManager
import br.com.jarvis.ai.ExecuTorchAIEngine
import br.com.jarvis.hybrid.HybridAIEngine
import br.com.jarvis.ai.ModelManager
import br.com.jarvis.memory.RoomMemoryRepository
import br.com.jarvis.speech.AndroidSpeechEngine
import br.com.jarvis.voice.AndroidVoiceEngine
import br.com.jarvis.tool.AgentOrchestrator
import br.com.jarvis.tool.AndroidTools
import br.com.jarvis.tool.ToolExecutor
import br.com.jarvis.tool.AndroidNativeTools
import br.com.jarvis.tool.LocalCommandEngine
import br.com.jarvis.tool.ToolResult
import br.com.jarvis.tool.ToolStatus
import br.com.jarvis.update.UpdateEngine
import br.com.jarvis.update.UpdateStatus

class JarvisApplication : Application() {
    internal val personal by lazy { PersonalAssistant(this) }
    internal val phone by lazy { PhoneTools(this) }
    internal val organizer by lazy {
        OrganizationTools(br.com.jarvis.tasks.Organization.get(this), br.com.jarvis.memory.PersonalProfile(memory))
    }
    val vision by lazy {
        br.com.jarvis.vision.VisionEngine().also { camera ->
            camera.queries.saveNote = { text ->
                organizer.store.save(br.com.jarvis.tasks.Entry(kind = "nota", title = text))
            }
            camera.queries.readText = { text ->
                assistantVoice.audio.useAudio {
                    assistantVoice.audio.playback { speechEngine.speak(text, assistantVoice.store.settings.value.speech) {} }
                }
            }
        }
    }
    val desktops by lazy { br.com.jarvis.desktop.DesktopConnectionManager(this) }
    val remoteDesktop by lazy {
        br.com.jarvis.remote.RemoteDesktopEngine(desktops::remoteHost, listOf(
            br.com.jarvis.remote.RustDeskProvider(this), br.com.jarvis.remote.RdpProvider(this),
        ))
    }
    internal val assistantVoice by lazy {
        AssistantVoice(VoiceStore(memory)) {
            withContext(Dispatchers.IO) {
                try {
                    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val apps = packageManager.queryIntentActivities(launcher, 0).take(40)
                        .map { it.loadLabel(packageManager).toString().take(60) }
                    val aliases = if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        memory.observe(br.com.jarvis.memory.MemoryKind.Preference, 200).first()
                            .filter { !it.recall && it.title.startsWith("Apelido de contato: ") }
                            .take(10).flatMap { listOf(it.title.substringAfter(": "), it.text) }
                    } else emptyList()
                    aliases + apps
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
    }
    val memory by lazy { RoomMemoryRepository(this) }
    val models by lazy { ModelManager(this) }
    internal val intelligence by lazy { Intelligence(this) }
    val aiEngine by lazy { HybridAIEngine(this, ExecuTorchAIEngine(this, models)) { !intelligence.offline } }
    val voiceEngine by lazy { AndroidVoiceEngine(this) }
    val speechEngine by lazy { AndroidSpeechEngine(this) }
    val smartHome by lazy { SmartHomeSession { toolForeground } }
    val internet by lazy { InternetSession { !intelligence.offline } }
    val updates by lazy { UpdateEngine.get(this) }
    var toolForeground = false
    private val runtime by lazy {
        val tools = AndroidTools(this, memory, assistantVoice::offerAppFollowUp)
        val native = AndroidNativeTools(this, memory, { toolForeground }) {
            if (!updates.state.value.configured) {
                ToolResult(ToolStatus.Unavailable, "O canal de atualizações não está configurado.")
            } else {
                updates.check()
                val current = updates.state.value
                when (current.status) {
                    UpdateStatus.Available, UpdateStatus.Ready -> ToolResult.success(
                        "Versão " + current.latest?.versionName + " disponível em Configurações, Atualizações.",
                    )
                    UpdateStatus.Current -> ToolResult.success("A versão instalada está em dia, senhor.")
                    UpdateStatus.NoRelease -> ToolResult(ToolStatus.Unavailable, "O canal não informou uma versão publicada.")
                    else -> ToolResult(ToolStatus.Unavailable, "Não foi possível confirmar uma atualização. Veja Configurações, Atualizações.")
                }
            }
        }
        native.alternatives = intelligence.dialogue::contacts
        val registry = tools.registry(
            listOf(br.com.jarvis.tool.ToolDefinition("painelPC", "Selecionar arquivo, texto ou monitor no PC",
                mapOf("acao" to br.com.jarvis.tool.ToolParameter.Text("Ação", 10, Regex("capture|upload|download|gettext|sendtext")),
                    "valor" to br.com.jarvis.tool.ToolParameter.Text("Monitor", 2, Regex("[12]"))),
                localOnly = true, privateTurn = true, needsConfirmation = true) { call ->
                if (toolForeground && !getSystemService(KeyguardManager::class.java).isDeviceLocked) {
                    startActivity(android.content.Intent(this, br.com.jarvis.ui.ControlRequestActivity::class.java)
                        .putExtra("verb", call.text("acao")).putExtra("arg", if (call.text("acao") == "capture") call.text("valor") else "")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    ToolResult.success("Confira o pedido no painel do computador.", true)
                } else ToolResult(ToolStatus.Unavailable, "Abra o JARVIS.")
            }) + DesktopTools(desktops, showRemote = { id ->
                if (toolForeground && !getSystemService(KeyguardManager::class.java).isDeviceLocked) {
                    startActivity(br.com.jarvis.ui.RemoteActivity.intent(this, id)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } else false
            }) { action, pc ->
                getString(when (action) {
                    "lock" -> R.string.pc_lock
                    "restart" -> R.string.pc_restart
                    "shutdown" -> R.string.pc_shutdown
                    "open-vscode" -> R.string.pc_open_vscode
                    "open-notepad" -> R.string.pc_notepad
                    "remote" -> R.string.pc_remote
                    else -> error("Ação inválida")
                }, pc)
            }.definitions() + SmartHomeTools(smartHome).definitions() + InternetTools(internet).definitions() + native.definitions() +
                VisionCommandHandler(this, vision, aiEngine).definitions() + personal.definitions() + phone.definitions() + organizer.definitions() +
                WorkComputer(desktops, smartHome) {
                    toolForeground && !getSystemService(KeyguardManager::class.java).isDeviceLocked
                }.definitions(),
        )
        val executor = ToolExecutor(registry, tools.permissions(), {
            toolForeground && !getSystemService(KeyguardManager::class.java).isDeviceLocked
        })
        executor.permitted = intelligence::permitted
        executor.report = intelligence::report
        AgentOrchestrator(
            aiEngine, registry, executor,
            memory = memory,
            audit = { name, status -> if (aiEngine.technicalHistory.value) memory.recordTool(name, status) },
            localCommands = LocalCommandEngine(visualActive = { vision.controls.value.open }),
        ).apply {
            preferExplicit = true
            memoriesUsed = { count -> intelligence.trace.update { it.copy(memories=count) } }
        } to Expansion(organizer, phone::command, registry, executor, intelligence)
    }
    val agent get() = runtime.first
    internal val expansion get() = runtime.second
}
