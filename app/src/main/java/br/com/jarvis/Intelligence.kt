package br.com.jarvis

import android.content.Context
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.intelligence.*
import br.com.jarvis.tool.*
import kotlinx.coroutines.flow.*

internal enum class Processing { Automatic, Local, PreferLocal, Cloud, Economy, Quality }
internal data class Trace(
    val intent: String = "—", val route: String = "—", val tool: String = "—",
    val state: String = "—", val memories: Int = 0, val parseUs: Long = 0,
    val executionMs: Long = 0, val totalMs: Long = 0, val failures: List<String> = emptyList()
)

internal class Intelligence(private val app: JarvisApplication) {
    private val settings = app.getSharedPreferences("intelligence",Context.MODE_PRIVATE)
    val dialogue = Dialogue()
    private val mutableMode = MutableStateFlow(Processing.entries.firstOrNull { it.name==settings.getString("mode","Automatic") } ?: Processing.Local)
    private val mutableLevel = MutableStateFlow(settings.getInt("level",2))
    private val mutableLearn = MutableStateFlow(settings.getBoolean("learn",false))
    private val mutableSuggest = MutableStateFlow(settings.getBoolean("suggest",false))
    val mode = mutableMode.asStateFlow()
    val level = mutableLevel.asStateFlow()
    val learn = mutableLearn.asStateFlow()
    val suggest = mutableSuggest.asStateFlow()
    val trace = MutableStateFlow(Trace())
    val offline get() = mode.value == Processing.Local
    private var started = 0L
    private var previous = ""
    private var lastOpen = 0L
    private val counts = mutableMapOf<String,Int>()
    private var generation = 0
    private var turn = 0

    fun configure(processing: Processing=mode.value, autonomy: Int=level.value,
                  learning: Boolean=learn.value, suggestions: Boolean=suggest.value) {
        require(autonomy in 1..3)
        settings.edit().putString("mode",processing.name).putInt("level",autonomy)
            .putBoolean("learn",learning).putBoolean("suggest",suggestions).apply()
        mutableMode.value=processing
        mutableLevel.value=autonomy
        mutableLearn.value=learning
        mutableSuggest.value=suggestions
        if (!learning || !suggestions) { counts.clear(); previous="" }
        if (offline) app.internet.cancelPending()
    }

    fun reset() {
        generation++
        dialogue.clear()
        app.personal.clearDraft()
        app.agent.clearReferences()
        counts.clear()
        previous=""
        trace.value=Trace()
    }

    fun begin(raw: String): Decision {
        started=System.nanoTime()
        turn=generation
        val d=dialogue.interpret(raw)
        if (d.intent==Intent.Stop || fold(raw).startsWith("na verdade")) app.personal.clearDraft()
        trace.value=Trace(d.intent.name,"Regras locais",state="Recebida",
            parseUs=(System.nanoTime()-started)/1000, failures=trace.value.failures)
        return d
    }

    fun route(selected: AIProvider, installed: Boolean, raw: String): AIProvider {
        val complex = raw.length>240 || Regex("analise|compare|planeje|redija|detalhe|documento").containsMatchIn(fold(raw))
        val manager = app.getSystemService(android.app.ActivityManager::class.java)
        val info=android.app.ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
        val saving = app.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
        val useLocal = when(mode.value) {
            Processing.Local -> true
            Processing.Economy -> installed
            Processing.PreferLocal -> installed && !info.lowMemory
            Processing.Automatic -> installed && !info.lowMemory && !saving && !complex
            Processing.Cloud, Processing.Quality -> false
        }
        return if (useLocal) AIProvider.Llama else selected
    }

    suspend fun recall(query:String):String {
        val records=app.memory.retrieve(query)
        trace.update { it.copy(memories=records.size) }
        return when(records.size) {
            0 -> "Não encontrei essa informação nas memórias autorizadas."
            1 -> "Encontrei esta memória relacionada. " + records.first().text
            else -> "Há várias memórias relacionadas. Confira os registros em Memórias."
        }
    }

    fun limit(configured: Int) = if (mode.value==Processing.Economy) 1 else configured

    fun permitted(call: ToolCall): Boolean {
        val type=(call.parameters["tipo"] as? ToolValue.Text)?.value
        if(call.name in online && call.parameters.values.filterIsInstance<ToolValue.Text>().any {
            br.com.jarvis.memory.containsLikelyCredential(it.value)
        }) return false
        if (offline && (call.name in online || type in setOf("mail","where","distance","maps","search","brief"))) return false
        if (level.value!=1) return true
        if (call.name=="organizar") return (call.parameters["pedido"] as? ToolValue.Text)?.value?.let {
            fold(it) in setOf("minhas tarefas","tarefas de hoje","tarefas de amanha","tarefas pendentes","meus lembretes",
                "minhas anotacoes","minhas rotinas","quais tarefas estao atrasadas","leia minha lista de compras")
        }==true
        return call.name in readOnly || call.name=="consultarPessoal" && type in setOf("agenda","due","contact","inbox")
    }
    fun report(call: ToolCall,result: ToolResult, elapsed: Long) {
        trace.update {
            it.copy(route=if(call.name in online) "Consulta externa" else "Ferramenta autorizada",tool=call.name,state=result.status.name,executionMs=it.executionMs+elapsed,
                failures=if(result.status==ToolStatus.Success) it.failures else
                    (it.failures+"${call.name} · ${result.status.name}").takeLast(4))
        }
    }
    fun finish(d: Decision): String {
        if (turn!=generation) { dialogue.clear(); return "" }
        val t=trace.value
        val ok=t.state==ToolStatus.Success.name
        val source=when {
            t.state.endsWith("etapas") -> "Consultei as etapas do plano. Confira cada resultado na resposta."
            t.tool!="—" && !ok -> "A ferramenta não confirmou o resultado."
            t.tool in online -> "Usei uma consulta externa autorizada."
            t.tool=="definirPerfil" -> "A preferência foi salva no seu perfil após a confirmação. Confira ou altere em Organização."
            t.tool=="autorizarPessoal" -> "Usei a integração pessoal escolhida. Confira o resultado no aplicativo de destino."
            t.tool!="—" -> "Consultei a ferramenta ${t.tool}."
            t.memories>0 -> "Consultei memórias autorizadas. Confira os registros em Memórias."
            t.route!="Regras locais" -> "A resposta veio do modelo. Não tenho uma fonte independente."
            else -> "Usei regras locais ou o perfil. Não tenho uma fonte externa."
        }
        dialogue.finish(d,ok,source)
        trace.update { it.copy(totalMs=(System.nanoTime()-started)/1_000_000,
            state=if (it.state=="Recebida") "Resposta" else it.state) }
        if (learn.value && suggest.value && ok && d.intent==Intent.Open && d.device=="pc") {
            val pair="$previous e ${d.entity}"
            val now=System.nanoTime()
            val valid=now-lastOpen in 0..120_000_000_000L && previous.isNotEmpty() && previous!=d.entity
            lastOpen=now
            previous=d.entity
            if (valid) {
                counts[pair]=(counts[pair]?:0)+1
                if(counts[pair]==3) return "\nVocê costuma abrir $pair. Deseja cadastrar uma rotina em Organização?"
            }
        } else previous=""
        return ""
    }

    private companion object {
        val online=setOf("pesquisarInternet","consultarPagina","consultarClima","consultarPrevisao","consultarCripto",
            "consultarApi","consultarDolar","consultarEuro","verificarAtualizacoes")
        val readOnly=setOf("consultarHora","consultarData","consultarBateria","consultarMemoria","calcularLocal",
            "pcControloverview","pcControldisks","pcControlchanges","pcControlprojects","dadosAusentes")
    }
}
