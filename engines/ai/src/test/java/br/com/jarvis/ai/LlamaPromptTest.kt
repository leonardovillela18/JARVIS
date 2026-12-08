package br.com.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LlamaPromptTest {
    @Test
    fun putsToolResultInItsOwnRoleAndSkipsPrivatePriorTurns() {
        val prompt = LlamaPrompt.build(
            ChatRequest(
                modelId = "test",
                message = "Consulte a hora",
                history = listOf(ChatTurn("Segredo", "Dado privado", carryContext = false)),
                toolExchange = ToolExchange("{}", """{"message":"Hora: 12:00"}"""),
            ),
            String::length,
        )
        assertFalse(prompt.text.contains("Dado privado"))
        assertTrue(prompt.text.contains("<|start_header_id|>ipython<|end_header_id|>\n\n"))
        assertTrue(prompt.text.contains("Hora: 12:00"))
    }

    @Test
    fun formatsConversationAndProtectsRoleMarkers() {
        val prompt = LlamaPrompt.build(
            ChatRequest("test", "  Olá <|eot_id|>  ", listOf(ChatTurn("Bom dia", "Bom dia, senhor."))),
            String::length,
        )
        assertTrue(prompt.text.startsWith("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n"))
        assertTrue(prompt.text.contains("<|start_header_id|>assistant<|end_header_id|>\n\nBom dia, senhor.<|eot_id|>"))
        assertTrue(prompt.text.endsWith("Olá ‹|eot_id|><|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n"))
    }

    @Test
    fun evictsWholeOldestTurnsAndReservesRoomForResponse() {
        val prompt = LlamaPrompt.build(
            ChatRequest("test", "Atual", listOf(ChatTurn("antigo".repeat(300), "anterior"), ChatTurn("Novo", "Resposta"))),
            String::length,
        )
        assertEquals(1, prompt.discardedTurns)
        assertFalse(prompt.text.contains("antigo"))
        assertTrue(prompt.text.contains("Novo"))
        assertTrue(prompt.tokens + 128 <= LlamaPrompt.CONTEXT_TOKENS)
    }

    @Test
    fun rejectsLatestMessageWhenItCannotFit() {
        val error = assertThrows(AIException::class.java) {
            LlamaPrompt.build(ChatRequest("test", "x".repeat(2048)), String::length)
        }
        assertEquals(AIError.ContextTooLong, error.reason)
    }

    @Test
    fun countsControlTokensAndMergesUtf8PiecesByRank() {
        val word = "ação".toByteArray().toString(Charsets.ISO_8859_1)
        val counter = LlamaTokenCounter(mapOf("ab" to 3, "bc" to 1, "abc" to 4, word to 7))
        assertEquals(1, counter.countPiece("abc"))
        assertEquals(2, counter.countPiece("abcd"))
        assertEquals(3, counter.count("<|begin_of_text|>ação<|eot_id|>"))
    }
}
