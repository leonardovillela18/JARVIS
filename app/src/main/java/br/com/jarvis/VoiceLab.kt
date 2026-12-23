package br.com.jarvis

import br.com.jarvis.intelligence.Dialogue
import br.com.jarvis.intelligence.Intent
import br.com.jarvis.planner.splitCommands
import br.com.jarvis.tool.*
import br.com.jarvis.voice.normalizedSpeech
import kotlin.math.ceil

internal object VoiceLab {
    private val templates=listOf(
        "Jarvis, abre o zap","Olá Jarvis, entra no Discord","Ligue para Vitória","Ajuste o volume para 30%",
        "Que horas são?","Como está o PC?","Alarme para 07:30","Clima em Franca",
        "Me diga a hora e depois abra o Discord no computador","Agora minimize ele")
    val phrases=buildList {
        addAll(templates)
        for(i in 1..9) {
            val person=listOf("Ana","Luís","André","Maria","José","João","Luísa","Paulo","Bianca")[i-1]
            val city=listOf("Ribeirão Preto","Natal","Manaus","São Paulo","Curitiba","Belém","Recife","Santos","Brasília")[i-1]
            val app=listOf("Spotify","Chrome","Edge","Telegram","Firefox","YouTube","Discord","Steam","WhatsApp")[i-1]
            addAll(listOf("Abra o $app no celular","Jarvis, abra o $app no computador","Ligue para $person",
                "Ajuste o volume para ${i*9}%","Quanto é $i vezes 7?","Me lembre de ligar para $person amanhã",
                "Defina um alarme para 0$i:15","Como está o clima em $city?",
                "Me diga a hora e depois abra o $app no PC","Não ligue para $person"))
        }
    }
    data class Reading(val intent:String,val parameters:String?,val finalText:String)
    fun inspect(text:String):Reading {
        val clean=br.com.jarvis.intelligence.fold(text).replaceFirst(Regex("^(?:(?:ola|oi|hey|hello) )?jarvis,? +"),"")
        val parts=splitCommands(clean)
        if(parts.size>1) {
            val steps=parts.map(::inspect)
            return Reading(steps.joinToString(" + "){it.intent},steps.joinToString("|"){it.parameters.orEmpty()},clean)
        }
        val d=Dialogue().interpret(clean)
        if(d.intent!=Intent.Pass)return Reading(d.intent.name,d.entity.takeIf { it.isNotEmpty() }?.let {
            "$it|${d.device}|${d.date}|${d.input}"
        },d.input)
        if(clean.matches(Regex("quanto e [0-9]+ vezes [0-9]+")))return Reading("calcularLocal",clean,clean)
        val call=personalCall(clean) ?: controlCall(clean) ?: (LocalCommandEngine().interpret(clean) as? LocalCommand.Execute)?.call
        return if(call!=null)Reading(call.name,call.parameters.takeIf { it.isNotEmpty() }?.toString(),clean)
        else Reading("—",null,clean)
    }

    data class Trial(val text:Boolean,val intent:Boolean?,val parameters:Boolean?,val ms:Long,val failed:Boolean)
    fun trial(prompt:String,result:String?,ms:Long):Trial {
        val expected=inspect(prompt)
        val got=result?.let(::inspect)
        return Trial(result!=null && normalizedSpeech(prompt)==normalizedSpeech(result),
            (expected.intent==got?.intent).takeIf { expected.intent!="—" },
            (expected.intent==got?.intent && expected.parameters==got?.parameters).takeIf { expected.parameters!=null },
            ms,result==null)
    }
    // Only scalars cross the export boundary. No text, audio, package names or device IDs.
    fun report(rows:List<Trial>,wake:List<Boolean>):String {
        fun rate(data:List<Boolean>)=if(data.isEmpty())"—" else
            "${data.count { it }}/${data.size} (${100*data.count { it }/data.size}%)"
        val times=rows.map { it.ms }.sorted()
        return listOf("Ativação · "+rate(wake),"Transcrição · "+rate(rows.map { it.text }),
            "Intenção · "+rate(rows.mapNotNull { it.intent }),"Parâmetros · "+rate(rows.mapNotNull { it.parameters }),
            "Média / p95 (ms) · "+if(times.isEmpty())"—" else "${times.average().toLong()} / ${times[ceil(times.size*.95).toInt()-1]}",
            "Falhas de captura · ${rows.count { it.failed }}").joinToString("\n")
    }
}
