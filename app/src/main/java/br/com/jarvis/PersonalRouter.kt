package br.com.jarvis

import br.com.jarvis.tool.*
import br.com.jarvis.utility.normalize

internal fun personalCall(input: String): ToolCall? {
    val text = normalize(input)
    val raw = input.trim().replaceFirst(Regex("(?i)^jarvis,? +"),"")
    fun request(kind: String, approve: Boolean = false) =
        namedCall(if (approve) "autorizarPessoal" else "consultarPessoal","tipo" to kind,"pedido" to raw)
    Regex("(?:lembre que )?([a-z ]+) e (minha |meu |a minha |o meu )(namorada|namorado|esposa|marido|mae|pai|irma|irmao)").matchEntire(text)?.let {
        return namedCall("salvarApelidoContato","nome" to it.groupValues[1],"apelido" to it.groupValues[3])
    }
    Regex("lembre que (.+) e (minha |meu |a minha |o meu )(.+)").matchEntire(text)?.let {
        return namedCall("salvarApelidoContato","nome" to it.groupValues[1],"apelido" to it.groupValues[3])
    }
    return when {
        text.startsWith("sai para almocar as ") && "cinco minutos antes" in text -> request("lunch",true)
        text in setOf("vou dirigir","ative o modo dirigir","encerre o modo dirigir","cheguei, pode encerrar o modo dirigir") -> request("driving")
        text.startsWith("responda que ") -> request("reply",true)
        text.startsWith("adicione ") && text.endsWith(" aos contatos prioritarios") -> request("priority",true)
        text.startsWith("qual e o telefone d") || text.startsWith("qual o telefone d") -> request("contact")
        text == "abra o whatsapp" || text.startsWith("abra a conversa ") ||
            Regex("^(mande|envie|prepare|avise|diga para|corrija|cancele a mensagem|revise a mensagem|confirme a mensagem|envie a mensagem preparada).*").matches(text) &&
            (text.contains("mensagem") || text.startsWith("avise ") || text.startsWith("mande para ")) -> request("whatsapp",true)
        text.startsWith("quem me chamou") || text.startsWith("quem me mandou mensagem") ||
            text.startsWith("o que perdi") || text.startsWith("leia a ultima mensagem") ||
            text.startsWith("recebi alguma mensagem") || text.startsWith("leia minhas mensagens") ||
            Regex("^(tenho|resuma|quantas|minhas|pesquise|liste|leia).*notifica.*").matches(text) -> request("inbox")
        text in listOf("bom dia","bom dia, jarvis","resumo do dia","resumo diario") ||
            Regex("resumo (da manha|da tarde|da noite|profissional|pessoal|rapido|completo)").matches(text) -> request("brief")
        Regex("^(marque |agende |adicione .*(?:as |dias uteis)|edite (?:a |o )?(?:reuniao|evento|consulta)|cancele (?:a |o )?(?:reuniao|evento|consulta)).*").matches(text) &&
            !text.contains("concluid") && !text.contains("lista de compras") -> request("event",true)
        text.startsWith("agenda entre ") || text.startsWith("estou livre") || text.startsWith("quais compromissos") || text.startsWith("quando e meu proximo compromisso") ||
            text.startsWith("agenda de ") || text in listOf("o que tenho amanha","meus calendarios","compromissos de hoje","horarios livres hoje") -> request("agenda")
        Regex("^(todo |toda |de segunda a sexta |a cada ).*me lembre.*").matches(text) ||
            text.startsWith("adie o lembrete ") || text.startsWith("cancele o lembrete ") -> request("reminder",true)
        text in listOf("lembretes atrasados","proximos lembretes") -> request("due")
        Regex("^(tenho|recebi|resuma|procure|liste|busque|prepare|envie|transforme|crie).*e-?mail.*").matches(text) -> request("mail",true)
        text.startsWith("distancia entre ") -> request("distance",true)
        text in listOf("onde estou","qual e minha cidade","qual e meu endereco atual") -> request("where")
        text.endsWith(" no waze") || text.startsWith("abra a rota para ") ||
            text.endsWith(" perto de mim") || text.endsWith(" proximo") && text.startsWith("procure ") -> request("maps",true)
        text in listOf("qual musica esta tocando no celular","quem canta essa musica","qual o titulo do video","progresso da musica",
            "passe para a proxima","volte a musica anterior","pause o spotify","retome o spotify","pause o video","retome o video",
            "avance o video","volte o video","dispositivos de audio") -> request("media")
        text == "qual musica esta tocando no computador" -> controlCall("qual musica esta tocando")
        text == "coloque musica no computador" -> controlCall("retome a musica do computador")
        text in listOf("abra o spotify","coloque uma musica","abra minhas musicas curtidas","coloque uma musica no youtube") ||
            Regex("^(pesquise|busque|toque|abra|coloque) .* (no youtube|no spotify)").matches(text) ||
            text.startsWith("toque minha playlist ") || text.endsWith("playlist para dirigir") -> request("search",true)
        Regex("""^(?:leia|responda|envie|mande|prepare|corrija|acesse|consulte|recebi|procure|mostre|busque) .*\b(?:whatsapp|mensagens?|notificacoes|gmail|emails?|e-mails?)\b.*""").matches(text) -> request("privateFallback")
        else -> null
    }
}

internal fun messageParts(raw: String): Pair<String,String>? {
    val match = Regex("""(?i)^(?:mande|envie|prepare|avise) (?:uma mensagem |a mensagem )?(?:para )?(?:a |o )?(.+?) (?:dizendo )?que (.+)$""").matchEntire(raw)
    return match?.let { it.groupValues[1] to it.groupValues[2] }
}
