package br.com.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeCommandTest {
    @Test fun recognizesExplicitFeedAndPlayerCommands() {
        assertEquals(YouTubeCommand.Next, YouTubeCommand.fromSpeech("Próximo vídeo!"))
        assertEquals(YouTubeCommand.Previous, YouTubeCommand.fromSpeech("Vídeo anterior"))
        assertEquals(YouTubeCommand.Play, YouTubeCommand.fromSpeech("Jarvis, sim, iniciar esse vídeo."))
        assertEquals(YouTubeCommand.Exit, YouTubeCommand.fromSpeech("Sair do vídeo, por favor"))
        assertEquals(YouTubeCommand.Stop, YouTubeCommand.fromSpeech("Parar controle do YouTube"))
    }

    @Test fun ignoresNegationsAndOrdinaryConversation() {
        assertNull(YouTubeCommand.fromSpeech("Não abra o próximo vídeo"))
        assertNull(YouTubeCommand.fromSpeech("O próximo vídeo que eu gravei fica no meu celular"))
        assertNull(YouTubeCommand.fromSpeech("Abre o Instagram"))
    }
}
