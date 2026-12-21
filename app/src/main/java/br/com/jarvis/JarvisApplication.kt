package br.com.jarvis

import android.app.Application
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
    val vision = br.com.jarvis.vision.VisionEngine()
    val desktops by lazy { br.com.jarvis.desktop.DesktopConnectionManager(this) }
    val remoteDesktop by lazy {
        br.com.jarvis.remote.RemoteDesktopEngine(desktops::remoteHost, listOf(
            br.com.jarvis.remote.RustDeskProvider(this), br.com.jarvis.remote.RdpProvider(this),
        ))
    }
    internal val assistantVoice = AssistantVoice()
    val memory by lazy { RoomMemoryRepository(this) }
    val models by lazy { ModelManager(this) }
    val aiEngine by lazy { HybridAIEngine(this, ExecuTorchAIEngine(this, models)) }
    val voiceEngine by lazy { AndroidVoiceEngine(this) }
    val speechEngine by lazy { AndroidSpeechEngine(this) }
    val smartHome by lazy { SmartHomeSession { toolForeground } }
    val internet by lazy { InternetSession() }
    val updates by lazy { UpdateEngine.get(this) }
    var toolForeground = false
    val agent by lazy {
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
        val registry = tools.registry(
            DesktopTools(desktops, showRemote = { id ->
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
                VisionCommandHandler(this, vision, aiEngine).definitions(),
        )
        AgentOrchestrator(
            aiEngine, registry, ToolExecutor(registry, tools.permissions(), {
                toolForeground && !getSystemService(KeyguardManager::class.java).isDeviceLocked
            }),
            memory = memory,
            audit = { name, status -> if (aiEngine.technicalHistory.value) memory.recordTool(name, status) },
            localCommands = LocalCommandEngine(visualActive = { vision.controls.value.open }),
        )
    }
}
