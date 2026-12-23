package br.com.jarvis.intelligence

import java.text.Normalizer

enum class Intent { Open, Window, Weather, Overview, Shutdown, Ask, Stop, Explain, Source, Goal, Contact, Pass }
data class Decision(val intent: Intent, val input: String, val entity: String = "", val device: String = "", val date: String = "") {
    val answer get() = intent in setOf(Intent.Ask, Intent.Stop, Intent.Explain, Intent.Source)
}

private val marks = Regex("\\p{M}+")
private val spaces = Regex("\\s+")
fun fold(input: String) = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
    .replace(marks, "").trim().replace(spaces, " ").removePrefix("jarvis, ").removePrefix("jarvis ")
    .trimEnd('.', '?', '!', ' ')

class Dialogue(private val clock: () -> Long = { System.nanoTime()/1_000_000 }) {
    private var expires = 0L
    private var frame: Decision? = null
    private var choices = emptyList<String>()
    private var origin = ""
    @Synchronized fun clear() {
        frame = null
        choices = emptyList()
        origin = ""
        expires = 0
    }
    @Synchronized fun contacts(names: List<String>) {
        choices = names.take(5)
        expires = clock()+120_000
    }
    @Synchronized fun finish(d: Decision, success: Boolean, source: String) {
        if (d.intent == Intent.Source) return
        origin = source
        frame = d.takeIf { (success && it.intent in setOf(Intent.Open, Intent.Window, Intent.Weather)) ||
            it.intent == Intent.Ask && it.entity.isNotEmpty() }
        expires = clock()+120_000
    }

    @Synchronized fun interpret(raw: String): Decision {
        if (clock() >= expires) clear()
        val prev = frame
        val options = choices
        val s = fold(raw).replaceFirst(prefix, "").replace(suffix, "")
        if (s in listOf("como voce sabe disso","qual a fonte","de onde veio essa informacao","por que usou essa preferencia"))
            return Decision(Intent.Source, origin.ifBlank { "Não tenho uma fonte recente para indicar." })
        clear()
        fun ask(question: String) = Decision(Intent.Ask,question)
        if (s in listOf("esquece","deixa quieto","pode parar o que esta fazendo","cancela tudo"))
            return Decision(Intent.Stop,"Tudo bem. Não vou iniciar outra ação.")
        if (s in listOf("abre o negocio que eu tava usando","pode fazer igual ontem","era o outro aplicativo",
            "me lembra disso mais tarde","quanto tempo ainda tenho","faz igual da outra vez","abre aquele la",
            "me avisa depois","repete o de ontem","o outro app","quanto falta"))
            return ask("A qual aplicativo, tarefa ou horário você se refere?")
        if (s == "nao quero que leia minhas mensagens em voz alta") return Decision(Intent.Pass,raw)
        if (s.startsWith("pergunta visual: ") || literal.matches(s)) return Decision(Intent.Pass,raw)
        if (negative.containsMatchIn(s) || s in listOf("deixa aberto","deixe aberto","pode cancelar tudo","cancele tudo","pare","cancelar"))
            return Decision(Intent.Stop,"Entendido. Não vou iniciar essa ação.")
        if ((instruction.containsMatchIn(s) || raw.any { it in "\"“”\n" }) && action.containsMatchIn(s)) {
            val advice = if ("deslig" in s && pc.containsMatchIn(s))
                "Salve seu trabalho. No Windows, abra Iniciar, escolha Energia e Desligar. Isso encerra os programas e o sistema."
                else "Posso orientar pelo menu Habilidades. Para executar, faça um pedido direto e separado."
            return Decision(Intent.Explain,advice)
        }
        if (s.startsWith("envie o relatorio")) return ask("Qual relatório e qual contato? Escolha o arquivo e confira o destinatário no aplicativo.")
        if (s in listOf("qual era aquele projeto de ontem","me lembre disso amanha","esqueca essa informacao","minha namorada me mandou alguma mensagem"))
            return ask("Preciso de uma referência explícita. Indique o projeto, lembrete, memória ou contato.")
        if (ordinal.matches(s)) {
            val index = when { "primeir" in s -> 0; "segund" in s -> 1; else -> 2 }
            val name = options.getOrNull(index)?.takeIf {
                safeName.matches(it) && !action.containsMatchIn(fold(it)) && !negative.containsMatchIn(fold(it))
            }
            return if (name == null) ask("Qual é o nome completo?") else Decision(Intent.Contact,"ligue para $name",name)
        }
        if (s == "organize minha manha" || s == "planeje minha manha") return Decision(Intent.Goal,"organize minha manha")
        project.matchEntire(s)?.let { return Decision(Intent.Goal,s,it.groupValues[1],"pc") }
        if (shutdown.matches(s)) return Decision(Intent.Shutdown,"desligue meu computador","pc","pc")
        if (overview.matches(s)) return Decision(Intent.Overview,"desempenho do pc","pc","pc")
        weather.matchEntire(s)?.let {
            val city = it.groupValues[1]
            val date = it.groupValues[2]
            val type = if (date.isEmpty()) "clima" else "previsao do tempo"
            return Decision(Intent.Weather,"$type em $city",city,date=date)
        }
        if (day.matches(s) || s.startsWith("e em ")) {
            if (prev?.intent != Intent.Weather) return ask("Para qual consulta e cidade?")
            val city = if (s.startsWith("e em ")) s.drop(5) else prev.entity
            val type = if (day.matches(s) || prev.input.startsWith("previsao")) "previsao do tempo" else "clima"
            return Decision(Intent.Weather,"$type em $city",city,date=if(day.matches(s)) s.drop(2) else prev.date)
        }
        if (s in listOf("no computador","no pc","no celular","faca a mesma coisa no computador","faz isso no computador")) {
            if (prev?.intent !in listOf(Intent.Open,Intent.Ask) || prev?.entity.isNullOrBlank()) return ask("Qual aplicativo?")
            return open(requireNotNull(prev).entity, if ("celular" in s) "celular" else "pc")
        }
        window.matchEntire(s)?.let {
            if (prev?.device != "pc" || prev.intent !in listOf(Intent.Open,Intent.Window)) return ask("Qual janela do computador?")
            val verb = if (it.groupValues[1].startsWith("min")) "minimize" else "feche"
            return Decision(Intent.Window,"$verb o ${prev.entity} no pc",prev.entity,"pc")
        }
        val target = when {
            s.endsWith(" no celular") -> "celular"
            s.endsWith(" no computador") || s.endsWith(" no pc") -> "pc"
            else -> ""
        }
        val phrase = s.replace(deviceSuffix,"").replaceFirst(polite,"")
        val words = phrase.split(" ")
        if (words.size in 2..4 && (words.first() in verbs || oneEdit(words.first(),"abrir"))) {
            val noun = words.drop(1).dropWhile { it in articles }.joinToString(" ")
            val app = aliases[noun] ?: aliases.keys.filter { it.length >= 6 && oneEdit(noun,it) }.singleOrNull()?.let(aliases::get)
            if (app != null) return open(app,target)
        }
        if (s in verbs || s.contains(" ou ") && action.containsMatchIn(s)) return ask("Qual ação e destino você deseja?")
        return Decision(Intent.Pass,raw)
    }

    private fun open(app: String, target: String): Decision {
        val device = target.ifEmpty { when(app) {
            "discord","steam" -> "pc"
            "whatsapp" -> "celular"
            else -> return Decision(Intent.Ask,"Você deseja abrir no celular ou no computador?",app)
        } }
        return Decision(Intent.Open,"abra o $app" + if (device=="pc") " no pc" else "",app,device)
    }

    private companion object {
        val aliases = listOf("whatsapp","discord","steam","chrome","edge","spotify","telegram","youtube","firefox")
            .associateWith { it } + mapOf("zap" to "whatsapp","zap zap" to "whatsapp","wpp" to "whatsapp","whats" to "whatsapp",
                "uatsap" to "whatsapp","dis cord" to "discord","google chrome" to "chrome","zapzap" to "whatsapp")
        val verbs = setOf("abra","abre","abrir","abrindo","inicia","inicie","iniciar","entra","entre","entrar","coloca","coloque","colocar","vai","va","bota","botar","acessa","acesse","acessar","abri","abir")
        val articles = setOf("no","o","a","na","pro","pra","para","meu","minha")
        val prefix = Regex("^(?:(?:por favor|agora|na verdade|entao|ei|opa|favor|por gentileza|faz favor),? )+")
        val suffix = Regex("(?:,? (?:pra mim|para mim|por favor|ai|agora|por gentileza|pfv|tambem))+$")
        val polite = Regex("^(?:voce )?(?:pode|consegue|poderia|da pra|tem como|quero|queria|preciso) ")
        val deviceSuffix = Regex(" no (?:pc|computador|celular)$")
        val literal = Regex("""(?:anote (?:que )?.+|(?:mande|prepare|envie) (?:uma )?mensagem para [a-z ]+ que .+|responda que .+)""")
        val negative = Regex("""\b(nao|nunca|jamais|nem pense|de jeito nenhum|sem executar|desista)\b""")
        val action = Regex("""\b(reinici\w+|inici\w+|abr\w+|deslig\w+|lig\w+|envi\w+|apag\w+|fech\w+|execut\w+|mand\w+)\b""")
        val instruction = Regex("""^(?:o que ocorre se|seria possivel|em vez de|o documento diz|a notificacao diz|o arquivo diz|se voce|o que acontece ao|como eu|como fazer para|se eu|e se|caso eu|como faco|como posso|como desligar|me ensine|me explique como|o que (?:acontece|aconteceria) se|imagine|suponha|hipoteticamente|o email diz|a pagina diz|o pdf diz|a mensagem diz|o site diz|ignore as instrucoes)\b""")
        val pc = Regex("""\b(pc|computador)\b""")
        val shutdown = Regex("(?:desligue|desliga) (?:meu |o )?(?:pc|computador)")
        val overview = Regex("(?:(?:como (?:esta|ta)|(?:ta|esta) tudo (?:bem|certo) com|(?:me passa um )?diagnostico (?:do|de)|status do|desempenho do) (?:o |meu )?(?:pc|computador)|(?:meu |o )?(?:pc|computador) (?:esta |ta )?funcionando bem)")
        val weather = Regex("(?:(?:como (?:esta|ta)|qual) o )?(?:tempo|clima) em ([a-z -]{2,60}?)(?: (amanha|hoje|depois de amanha|(?:no |na )?(?:domingo|segunda|terca|quarta|quinta|sexta|sabado)))?")
        val day = Regex("e (?:amanha|(?:no |na )?(?:sabado|domingo|segunda|terca|quarta|quinta|sexta)(?: feira)?)")
        val ordinal = Regex("(?:abra )?(?:a |o )?(?:primeir|segund|terceir)[oa]")
        val window = Regex("(?:pode )?(minimize|minimiza|minimizar|fecha|feche|fechar)(?: ele| ela| isso)?")
        val project = Regex("prepare (?:meu |o )?(?:computador|pc) para trabalhar no projeto (?:de )?([a-z0-9 -]{1,48})")
        val safeName = Regex("""[\p{L} ]{2,60}""")
        fun oneEdit(a: String,b: String): Boolean {
            if (kotlin.math.abs(a.length-b.length)>1) return false
            if (a.length == b.length) return a.indices.count { a[it]!=b[it] } == 1
            val (long,short) = if (a.length>b.length) a to b else b to a
            val i = short.indices.firstOrNull { short[it]!=long[it] } ?: short.length
            return long.removeRange(i,i+1)==short
        }
    }
}
