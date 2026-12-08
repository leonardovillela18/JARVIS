package br.com.jarvis

import android.app.Application
import br.com.jarvis.ai.AIEngine
import br.com.jarvis.ai.ExecuTorchAIEngine
import br.com.jarvis.ai.ModelManager
import br.com.jarvis.memory.RoomMemoryRepository
import br.com.jarvis.speech.AndroidSpeechEngine
import br.com.jarvis.voice.AndroidVoiceEngine
import br.com.jarvis.tool.AgentOrchestrator
import br.com.jarvis.tool.AndroidTools
import br.com.jarvis.tool.ToolExecutor
import br.com.jarvis.update.UpdateEngine

class JarvisApplication : Application() {
    val memory by lazy { RoomMemoryRepository(this) }
    val models by lazy { ModelManager(this) }
    val aiEngine: AIEngine by lazy { ExecuTorchAIEngine(this, models) }
    val voiceEngine by lazy { AndroidVoiceEngine(this) }
    val speechEngine by lazy { AndroidSpeechEngine(this) }
    val smartHome by lazy { SmartHomeSession { toolForeground } }
    val internet by lazy { InternetSession() }
    val updates by lazy { UpdateEngine.get(this) }
    var toolForeground = false
    val agent by lazy {
        val tools = AndroidTools(this, memory)
        val registry = tools.registry(SmartHomeTools(smartHome).definitions() + InternetTools(internet).definitions())
        AgentOrchestrator(
            aiEngine, registry, ToolExecutor(registry, tools.permissions(), { toolForeground }),
            memory = memory, audit = memory::recordTool,
        )
    }
}
