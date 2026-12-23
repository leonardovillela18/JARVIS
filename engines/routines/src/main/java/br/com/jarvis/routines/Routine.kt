package br.com.jarvis.routines

import br.com.jarvis.planner.splitCommands
import java.time.LocalTime

data class Routine(val name: String, val triggers: List<String>, val actions: List<String>,
                   val enabled: Boolean, val condition: String, val confirm: Boolean) {
    fun available(now: LocalTime): Boolean = enabled && when (condition) {
        "" -> true
        "manha" -> now.hour in 5..11
        "tarde" -> now.hour in 12..17
        "noite" -> now.hour >= 18 || now.hour < 5
        else -> false
    }
    fun commands() = actions.flatMap(::splitCommands)
}

val templates = mapOf(
    "bom dia" to "cumprimentar;hora;data;previsao do tempo;tarefas de hoje;meus lembretes;bateria",
    "boa noite" to "tarefas de amanha;ajuste o volume para 20%;ative o modo silencioso",
    "trabalho" to "prepare o computador;aguarde o computador;abra o vs code no computador;abra meu projeto unico no vs code;abra o site do projeto unico;tenho alteracoes pendentes;tarefas de hoje",
    "gamer" to "prepare o computador;aguarde o computador;desempenho do pc;abra o discord no pc;abra o steam no pc;volume gamer 40;vamos jogar valorant",
    "encerrar expediente" to "tenho alteracoes pendentes;quais aplicativos estao abertos;feche o vs code;desligue o computador",
)
