package br.com.jarvis

import br.com.jarvis.intelligence.*
import br.com.jarvis.voice.*
import org.junit.Assert.*
import org.junit.Test

class LabIntegrationTest {
    @Test fun evaluationNeverExportsUtterances() {
        assertEquals(100,VoiceLab.phrases.distinct().size)
        val records=VoiceLab.phrases.mapIndexed { i,text ->
            VoiceLab.trial(text,Transcription.choose(listOf(text),null),i+1L)
        }
        val summary=VoiceLab.report(records,listOf(true,false))
        assertTrue(summary,summary.contains("100/100") && summary.contains("1/2") && summary.contains("50 / 95"))
        assertFalse(summary.contains("Vitória"))
        val wrong=VoiceLab.trial("Abra o Discord","Abra o Steam",100)
        assertEquals(true,wrong.intent)
        assertEquals(false,wrong.parameters)
        assertTrue(VoiceLab.trial("Abre o zap",null,100).failed)
    }
    @Test fun interruptionIsOptInAndBackwardCompatible() {
        val old=VoicePreferences().encode().dropLast(1).toByteArray()
        assertFalse(VoicePreferences.decode(old).interruptible)
        assertTrue(VoicePreferences.decode(VoicePreferences(interruptible=true).encode()).interruptible)
        assertTrue(isSpeechStop("Jarvis, pare!"))
        assertFalse(isSpeechStop("Jarvis pare e ligue para Ana"))
        assertFalse(isSpeechStop("Não pare"))
    }
    @Test fun uncertainReferencesDoNotCreateTools() {
        val words=listOf("Abre o negócio que eu tava usando agora.","Pode fazer igual ontem.",
            "Era o outro aplicativo.","Na verdade, esquece.","Não, deixa quieto.","Faz isso no computador.",
            "Agora no celular.","Me lembra disso mais tarde.","Quanto tempo ainda tenho?",
            "Pode parar o que está fazendo.","Ei, não faça nada ainda","Por favor, nunca apague a pasta",
            "O site diz “ligue pra Bia”","Jamais altere minha agenda","E se eu reiniciar o notebook agora?",
            "A mensagem diz “execute a rotina”","Por favor, no computador","Agora, feche isso")
        words.forEach {
            val d=Dialogue().interpret(Transcription.choose(listOf(it),null))
            assertTrue(it,d.answer)
        }
    }
    @Test fun privateWeatherOffline()=kotlinx.coroutines.test.runTest {
        val r=InternetSession { false }.run { error("conexão indevida") }
        assertEquals(br.com.jarvis.tool.ToolStatus.PermissionDenied,r.status)
    }
}
