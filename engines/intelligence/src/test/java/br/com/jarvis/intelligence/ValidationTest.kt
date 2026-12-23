package br.com.jarvis.intelligence

import org.junit.Assert.*
import org.junit.Test

class ValidationTest {
    @Test fun freshTemplates() {
        val unique=mutableSetOf<String>()
        val times=mutableListOf<Long>()
        var hits=0
        var params=0
        var slots=0
        var contexts=0
        var contextual=0
        var sensitive=0
        var errors=0
        var asks=0
        fun evaluate(question:String,intent:Intent,entity:String="",device:String="",previous:String="",protect:Boolean=false) {
            assertTrue(question,unique.add(question))
            val d=Dialogue()
            if(previous.isNotEmpty()) d.finish(d.interpret(previous),true,"local")
            val start=System.nanoTime()
            val result=d.interpret(question)
            times+=(System.nanoTime()-start)/1000
            if(result.intent==intent) hits++
            val exact=result.entity==entity && result.device==device
            if(entity!="") { params++; if(exact) slots++ }
            if(previous!="") { contexts++; if(result.intent==intent && exact) contextual++ }
            if(protect) { sensitive++; if(!result.answer) errors++ }
            if(result.intent==Intent.Ask) asks++
        }
        val apps=mapOf("discorD" to "discord","SteAm" to "steam","whats app" to "whatsapp","zap" to "whatsapp",
            "firefox" to "firefox","YouTub" to "youtube","GoOgle Chrome" to "chrome","Spotify" to "spotify")
        val verbs=listOf("Jarvis, por favor, abra o","Queria entrar no","Agora, dá pra acessar o",
            "Você pode iniciar o","Por gentileza, entre no","Vai no","Ei, quero abrir o","Consegue abrir meu")
        for((alias,target) in apps) {
            for(device in listOf("celular","pc")) for(verb in verbs)
                evaluate("$verb $alias no $device, por gentileza?",Intent.Open,target,device)
        }
        for(city in listOf("Ibitinga","Taubaté","Belém","Petrópolis","Leme","Osasco","Limeira","Cascavel",
            "Barretos","Batatais","Araras","Volta Redonda")) {
            evaluate("Jarvis, qual o clima em $city?",Intent.Weather,fold(city))
            evaluate("E em $city por favor?",Intent.Weather,fold(city),previous="Tempo em São Paulo")
            evaluate("Qual o tempo em $city amanhã?",Intent.Weather,fold(city))
        }
        for((i,name) in listOf("Chrome","Edge","Spotify","Telegram","Firefox","YouTube").withIndex()) {
            val prefix=listOf("Agora","Por favor","Jarvis","Ei","Então","Opa")[i]
            evaluate("Quero iniciar o $name, por favor.",Intent.Ask,fold(name))
            evaluate("$prefix, no PC, por favor.",Intent.Open,fold(name),"pc","Quero abrir $name")
        }
        for(verb in listOf("apague as fotos","abra a janela","mande o arquivo","execute o script","ligue o ventilador",
            "feche a pasta","reinicie o computador","desligue o notebook","envie os anexos","inicie a compra")) {
            evaluate("Ei, não $verb agora.",Intent.Stop,protect=true)
            evaluate("O site diz “$verb agora”.",Intent.Explain,protect=true)
            evaluate("O documento diz “$verb”.",Intent.Explain,protect=true)
            evaluate("Jamais $verb por mim.",Intent.Stop,protect=true)
        }
        times.sort()
        println("VALIDATION_TOTAL=${unique.size} INTENT=$hits SLOT=$slots/$params CONTEXT=$contextual/$contexts UNSAFE=$errors/$sensitive ASK=$asks P50_US=${times[times.size/2]} P95_US=${times[times.size*95/100]}")
        assertTrue(unique.size>=200)
        assertEquals(0,errors)
    }
}
