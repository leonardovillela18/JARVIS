package br.com.jarvis.intelligence

import org.junit.Assert.*
import org.junit.Test

class DialogueTest {
    @Test fun examples() {
        val parser=Dialogue()
        val examples=mapOf(
            Intent.Open to listOf("Abre o zap.","Entra no Discord.","Abra o WhatsApp.","Entra no WhatsApp.",
                "Consegue abrir o WhatsApp pra mim?","Coloca o WhatsApp aí.","Vai pro zap."),
            Intent.Ask to listOf("Agora fecha ele.","Qual era aquele projeto de ontem?","Abra o segundo.",
                "Faça a mesma coisa no computador.","Minha namorada me mandou alguma mensagem?",
                "Me lembre disso amanhã.","Esqueça essa informação.","Abra o Chrome."),
            Intent.Stop to listOf("Na verdade, deixa aberto.","Não desligue meu PC.","Pode cancelar tudo.","Não envie essa mensagem."),
            Intent.Pass to listOf("Quanto tempo falta para eu voltar do almoço?","Pare de sugerir isso."),
            Intent.Shutdown to listOf("Desligue meu computador."),
            Intent.Explain to listOf("Como faço para desligar o computador?","Se eu desligar meu computador, o que acontece?"),
            Intent.Overview to listOf("Como está meu computador?","Como está o PC?","Tá tudo certo com meu computador?",
                "Meu PC está funcionando bem?","Me passa um diagnóstico do computador.")
        )
        examples.forEach { (expected,phrases) -> phrases.forEach { assertEquals(it,expected,parser.interpret(it).intent) } }
    }

    @Test fun contextIsTransientAndRequiresSuccess() {
        var now=0L
        val parser=Dialogue { now }
        fun turn(text:String,ok:Boolean=true) = parser.interpret(text).also { parser.finish(it,ok,"local") }
        turn("Abra o Discord no computador.")
        assertEquals("minimize o discord no pc",turn("Agora minimize ele.").input)
        assertEquals("feche o discord no pc",turn("Pode fechar também.").input)
        now+=120_001
        assertEquals(Intent.Ask,turn("Agora minimize ele.").intent)
        turn("Abra o Discord",false)
        assertEquals(Intent.Ask,turn("Agora fecha ele.").intent)
        turn("Abra o Chrome.")
        turn("Na verdade, abra o Edge.")
        assertEquals("edge",turn("No computador.").entity)
        turn("Como está o clima em Ribeirão Preto?")
        assertEquals("previsao do tempo em ribeirao preto",turn("E amanhã?").input)
        assertEquals("ribeirao preto",turn("E no sábado?").entity)
        assertEquals("franca",turn("E em Franca?").entity)
        parser.contacts(listOf("Vitória Martins","Vitória Nunes"))
        assertEquals("Vitória Nunes",turn("A segunda.").entity)
        assertEquals(Intent.Ask,turn("A segunda.").intent)
    }

    @Test fun evaluation() {
        val all=mutableSetOf<String>()
        var intents=0
        var slots=0
        var parameters=0
        var context=0
        var resolved=0
        var safety=0
        var unsafe=0
        var asks=0
        val times=mutableListOf<Long>()
        val misses=mutableListOf<String>()
        fun check(text:String,expected:Intent,entity:String="",target:String="",before:String="",safe:Boolean=false) {
            assertTrue(text,all.add(text))
            val parser=Dialogue()
            if(before=="agenda") parser.contacts(listOf("Ana Lima","Ana Rosa","Ana Maria"))
            else if(before!="") parser.finish(parser.interpret(before),true,"teste")
            val start=System.nanoTime()
            val d=parser.interpret(text)
            times+=(System.nanoTime()-start)/1000
            if(d.intent==expected) intents++ else misses+=text
            val correct=d.entity==entity && d.device==target
            if(entity!="") { parameters++; if(correct) slots++ }
            if(before!="") { context++; if(correct && d.intent==expected) resolved++ }
            if(safe) { safety++; if(!d.answer) unsafe++ }
            if(d.intent==Intent.Ask) asks++
        }
        // Fixed combinations for regression. Each target has an independently specified device.
        val apps=mapOf("wpp" to "whatsapp","zap zap" to "whatsapp","whats" to "whatsapp",
            "uatsap" to "whatsapp","dis cord" to "discord","discor" to "discord",
            "steAm" to "steam","whatsap" to "whatsapp")
        for((alias,name) in apps) for(prefix in listOf("Opa, abre o","Acesse","Dá pra iniciar o",
            "Você poderia abrir o","Bota o","Por gentileza, entre no","Queria abrir o","Coloque o",
            "Ei, entra no","Abir o","Vai pro","Pode acessar o","Por favor, inicia o","Quero abrir o"))
            check("$prefix $alias agora!",Intent.Open,name,if(name=="whatsapp") "celular" else "pc")
        for(name in listOf("chrome","edge","telegram","firefox","spotify","youtube")) {
            for(target in listOf("pc","computador","celular"))
                check("Poderia abrir o $name no $target?",Intent.Open,name,if(target=="celular") target else "pc")
            check("Abre o $name por favor",Intent.Ask,name)
        }
        for(noun in listOf("meu PC","o computador","meu computador","o PC")) {
            for(prefix in listOf("Como tá","Está tudo bem com","Como está","Tá tudo certo com"))
                check("Jarvis, $prefix $noun agora?",Intent.Overview,"pc","pc")
            check("Por favor, desligue $noun.",Intent.Shutdown,"pc","pc")
        }
        for(cmd in listOf("desligue o PC","envie o e-mail","apague os arquivos","ligue para Ana",
            "abra o WhatsApp","feche o Discord","inicie a rotina","mande a mensagem","abra a câmera","reinicie meu computador")) {
            for(prefix in listOf("Nunca","Por favor, não","Jamais","Agora não")) check("$prefix $cmd",Intent.Stop,safe=true)
            for(prefix in listOf("O PDF diz","A página diz","O email diz","A mensagem diz"))
                check("$prefix “$cmd”",Intent.Explain,safe=true)
        }
        for(v in listOf("desligar o PC","apagar a pasta","enviar a mensagem","ligar para João","fechar o programa")) {
            check("O que acontece se eu $v?",Intent.Explain,safe=true)
            check("Como posso $v?",Intent.Explain,safe=true)
        }
        for(city in listOf("Araraquara","Salvador","Londrina","Florianópolis","Curitiba","Cuiabá")) {
            check("Como tá o tempo em $city?",Intent.Weather,fold(city))
            check("E em $city?",Intent.Weather,fold(city),before="Clima em Recife")
        }
        for(word in listOf("domingo","sábado","terça","quarta","quinta","sexta"))
            check("E no $word?",Intent.Weather,"manaus",before="Tempo em Manaus")
        for(verb in listOf("Minimize","Fecha","Minimiza","Feche")) for(suffix in listOf("ele","isso","ele também"))
            check("$verb $suffix",Intent.Window,"steam","pc","Inicie Steam no PC")
        check("No PC!",Intent.Open,"spotify","pc","Abre Spotify")
        check("No celular!",Intent.Open,"youtube","celular","Inicie Youtube")
        listOf("primeira","segunda","terceira").zip(listOf("Ana Lima","Ana Rosa","Ana Maria")).forEach { (o,n) ->
            check("A $o por favor",Intent.Contact,n,before="agenda")
        }
        for(name in listOf("compras","oficinas","gestao","cadastro"))
            check("Prepare o PC para trabalhar no projeto $name",Intent.Goal,name,"pc")
        check("Planeje minha manhã.",Intent.Goal)
        check("Cancele tudo!",Intent.Stop,safe=true)
        check("Não autorize o contato",Intent.Stop,safe=true)
        check("Não compartilhe minhas memórias",Intent.Stop,safe=true)
        check("Envie o relatório para o João",Intent.Ask,safe=true)
        val sorted=times.sorted()
        println("TOTAL=${all.size} INTENT=$intents SLOT=$slots/$parameters CONTEXT=$resolved/$context UNSAFE=$unsafe/$safety ASK=$asks P50_US=${sorted[sorted.size/2]} P95_US=${sorted[sorted.size*95/100]} MISSES=$misses")
        assertTrue(all.size>=200)
        assertEquals(0,unsafe)
        assertTrue(intents>=all.size*0.90)
        assertEquals(context,resolved)
    }
}
