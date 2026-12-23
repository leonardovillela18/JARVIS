package br.com.jarvis

import org.junit.Assert.*
import org.junit.Test

class ControlCommandsTest {
    @Test fun routineActions() {
        val actions = br.com.jarvis.routines.templates.getValue("gamer").split(";")
        assertTrue(actions.drop(2).all { controlCall(it) != null })
        assertTrue(br.com.jarvis.routines.templates.getValue("encerrar expediente").endsWith("desligue o computador"))
        assertEquals("painelPC", controlCall("mostre meu segundo monitor")!!.name)
        assertEquals("pcControlmedia", controlCall("qual musica esta tocando")!!.name)
        assertNull(controlCall("abra o vscode no meu pc"))
    }

    @Test fun scopedActions() {
        assertEquals("discord", controlCall("abra o discord no computador")!!.text("valor"))
        assertEquals("pcControlminimize", controlCall("minimize o chrome")!!.name)
        assertEquals("pcControloverview", controlCall("desempenho do pc")!!.name)
        assertEquals("pcControlchanges", controlCall("tenho alteracoes pendentes")!!.name)
        assertEquals("pcControlgame", controlCall("vamos jogar valorant")!!.name)
        assertEquals("30", controlCall("desligue meu computador daqui a 30 minutos")!!.text("valor"))
        assertNull(controlCall("abra o vs code no computador"))
        assertNull(controlCall("abra o chrome"))
        assertNull(controlCall("abra cmd.exe /c start no pc"))
    }
}
