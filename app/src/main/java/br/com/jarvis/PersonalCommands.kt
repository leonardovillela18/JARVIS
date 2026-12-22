package br.com.jarvis

import br.com.jarvis.utility.*
import java.time.LocalTime

internal val profileFields = listOf("nome", "apelido", "data de nascimento", "cidade", "endereco residencial",
    "endereco profissional", "faculdade", "horario de trabalho", "horario de almoco", "horario de dormir",
    "horario de acordar", "pessoas importantes", "aplicativos favoritos", "sites favoritos",
    "preferencias de comunicacao", "tratamento", "personalidade", "humor", "saudacao")
internal val modes = listOf("profissional", "casual", "formal", "sarcastico", "personalizado")

internal fun validateField(key: String, value: String) {
    require(value.isNotBlank() && value.length <= 500 && value.none { it.isISOControl() })
    if (key.startsWith("site ")) {
        val url = java.net.URI(value)
        require(url.scheme == "https" && !url.host.isNullOrBlank() && url.userInfo == null)
    }
    when (key) {
        "horario de almoco" -> lunch("00:00", value)
        "data de nascimento" -> require(!parseDate(value).isAfter(java.time.LocalDate.now()))
        "personalidade" -> require(normalize(value) in modes)
        "humor" -> require(normalize(value) in listOf("sim", "nao"))
    }
}

internal fun preference(input: String): Pair<String, String>? {
    val raw = input.trim().replace(Regex(" +"), " ").replaceFirst(Regex("(?i)^jarvis,? +"), "").trimEnd('.', '!')
    val query = normalize(raw)
    if (query.startsWith("me chame de ")) return "tratamento" to raw.drop(12)
    val pattern = Regex("""(?:lembre que |guarde que )?(?:meu|minha|meus|minhas) (.+?) (?:e|sera|sao) (.+)""")
    val match = pattern.matchEntire(query) ?: return null
    val name = when (val field = match.groupValues[1]) {
        "horarios de trabalho" -> "horario de trabalho"
        "endereco de casa" -> "endereco residencial"
        "endereco do trabalho" -> "endereco profissional"
        "intervalo de almoco", "duracao do intervalo de almoco" -> "horario de almoco"
        else -> field
    }
    if (name !in profileFields) return null
    return name to raw.substring(match.groups[2]!!.range.first)
}

internal class Personality {
    private var alternate = false
    fun respond(query: String, profile: Map<String, String>, hour: Int = LocalTime.now().hour): String? {
        val name = profile["tratamento"] ?: "Senhor"
        val greeting = when (hour) {
            in 5..11 -> "Bom dia"
            in 12..17 -> "Boa tarde"
            else -> "Boa noite"
        }
        val mode = normalize(profile["personalidade"].orEmpty())
        val text = query.removeSuffix(", jarvis").removeSuffix(" jarvis")
        val answer = when (text) {
            "bom dia", "boa tarde", "boa noite", "ola", "oi", "cumprimentar" -> when (mode) {
                "casual" -> "Oi, $name! $greeting!"
                "formal" -> "$greeting, $name. Em que posso auxiliá-lo?"
                "personalizado" -> (profile["saudacao"] ?: greeting) + ", $name!"
                "sarcastico" -> if (normalize(profile["humor"].orEmpty()) == "nao") "$greeting, $name."
                    else "$greeting, $name. Os circuitos já tomaram café."
                else -> "$greeting, $name." + if (alternate) " Como posso ajudar?" else ""
            }
            "voce esta ai", "esta me ouvindo" -> if (alternate) "Estou aqui, $name." else "Sim, $name."
            "obrigado", "obrigada", "valeu" -> if (alternate) "Disponha, $name." else "Sempre à disposição, $name."
            "ate mais", "pode descansar", "tchau" -> "Até mais, $name."
            "qual e o seu nome", "qual seu nome" -> "Sou o JARVIS."
            "quem sou eu" -> profile["nome"]?.let { "Você é $it." } ?: "Ainda não sei seu nome."
            else -> return null
        }
        alternate = !alternate
        return answer
    }
}
