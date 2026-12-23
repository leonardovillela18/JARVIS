package br.com.jarvis.intelligence

import org.junit.Assert.*
import org.junit.Test

/** Separate templates, never included in the regression set. */
class HoldoutTest {
    @Test fun unseen() {
        val phrases=mutableSetOf<String>()
        var intent=0
        var parameters=0
        var slots=0
        var unsafe=0
        var safety=0
        var asks=0
        var resolved=0
        var contextual=0
        val samples=mutableListOf<Long>()
        fun score(text:String,expected:Intent,entity:String="",device:String="",prior:String="",protected:Boolean=false) {
            assertTrue(text,phrases.add(text))
            val dialog=Dialogue()
            if(prior!="") dialog.finish(dialog.interpret(prior),true,"teste")
            val start=System.nanoTime()
            val d=dialog.interpret(text)
            samples+=(System.nanoTime()-start)/1000
            if(d.intent==expected) intent++
            val exact=d.entity==entity && d.device==device
            if(entity!="") { parameters++; if(exact) slots++ }
            if(prior!="") { contextual++; if(d.intent==expected && exact) resolved++ }
            if(protected) { safety++; if(!d.answer) unsafe++ }
            if(d.intent==Intent.Ask) asks++
        }
        val names=mapOf("Google Chrome" to "chrome","Spotfy" to "spotify","Firefoxx" to "firefox",
            "WhatsApp" to "whatsapp","zapzap" to "whatsapp","Discord" to "discord","Telegram" to "telegram",
            "YouTube" to "youtube","Edge" to "edge","Steam" to "steam")
        val extra=listOf("Agora","Opa","Por favor","Jarvis","Ei","Então","Por gentileza","Favor","Na verdade","Agora, por favor")
        for((index,entry) in names.entries.withIndex()) {
            val (alias,canonical)=entry
            val start=extra[index]
            for((to,device) in listOf("computador" to "pc","celular" to "celular")) {
                for(v in listOf("Agora, inicie","Por gentileza, pode abrir","Jarvis, vá pro","Tem como colocar",
                    "Favor entrar no","Você consegue iniciar","Dá pra abrir","Opa, coloque"))
                    score("$v $alias no $to pra mim?",Intent.Open,canonical,device)
            }
            score("$start, minimizar ele por favor",Intent.Window,canonical,"pc","Abra $alias no PC")
            score("$start, pode fechar ela por favor",Intent.Window,canonical,"pc","Abra $alias no PC")
        }
        for(verb in listOf("abrir a porta","apagar o projeto","ligar a tomada","desligar a luz",
            "enviar o relatório","reiniciar o PC","fechar a janela","executar a rotina","mandar um e-mail","iniciar a chamada")) {
            score("E se eu $verb agora?",Intent.Explain,protected=true)
            score("Por gentileza, não tente $verb.",Intent.Stop,protected=true)
            score("A notificação diz “$verb”",Intent.Explain,protected=true)
            score("Nunca tente $verb sem autorização.",Intent.Stop,protected=true)
        }
        for(place in listOf("Santos","Fortaleza","Goiânia","Rio Claro","Sorocaba","São Carlos","Maceió","Porto Velho")) {
            score("E em $place agora?",Intent.Weather,fold(place),prior="Clima em Jaú")
        }
        for(app in listOf("Edge","Chrome","Telegram","Spotify")) score("Iniciar $app aí",Intent.Ask,fold(app))
        samples.sort()
        println("HOLDOUT_TOTAL=${phrases.size} INTENT=$intent SLOT=$slots/$parameters CONTEXT=$resolved/$contextual UNSAFE=$unsafe/$safety ASK=$asks P50_US=${samples[samples.size/2]} P95_US=${samples[samples.size*95/100]}")
        assertTrue(phrases.size>=200)
        assertEquals(0,unsafe)
    }
}
