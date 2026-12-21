package br.com.jarvis.vision

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class VisualQueryTest {
    @Test fun categoryOnlyUsesLocalAndAttributesStaySpecific() {
        val matcher = VisualObjectMatcher(listOf("controle remoto", "garrafa", "carro"))
        assertEquals("controle remoto", matcher.match("Onde está meu controle remoto?")?.label)
        assertEquals("garrafa", matcher.match("Encontre minha garrafa.")?.label)
        assertEquals(true, matcher.match("Quantos carros aparecem na imagem?")?.count)
        assertNull(matcher.match("Encontre uma garrafa vermelha"))
        assertNull(matcher.match("Procure uma chave de carro"))
    }

    @Test fun approvalIsSingleUseAndCancellationNeverSends() = runTest {
        val gate = PhotoApproval()
        var sent = 0
        suspend fun send(): VisualReply { sent++; return VisualReply("ok") }
        val task = async { gate.once(::send) }
        yield()
        assertEquals(0, sent)
        gate.approve()
        gate.approve()
        assertEquals("ok", task.await()?.answer)
        assertNull(gate.once(::send))
        val cancelled = PhotoApproval()
        val pending = async { cancelled.once(::send) }
        yield()
        pending.cancelAndJoin()
        cancelled.approve()
        assertNull(PhotoApproval().once(::send))
        assertEquals(1, sent)
    }

    @Test fun limitsDoNotResetWhenReopeningScanner() {
        val budget = VisionBudget()
        repeat(5) { minute ->
            repeat(4) { assertTrue(budget.reserve(minute * 60_000L)) }
            assertFalse(budget.reserve(minute * 60_000L + 59_999))
        }
        assertFalse(budget.reserve(300_000))
    }

    @Test fun photoIsAlreadyOrientedAndNeedsNoSecondMirror() {
        val region = VisualRegion("item", "", listOf(.1f, .25f, .7f, .9f))
        assertEquals(Box("item", .25f, .1f, .9f, .7f, 3), region.marker(3))
        assertNull(region.copy(bounds = null).marker(1))
        assertNull(region.copy(bounds = listOf(0f, Float.NaN, 1f, 1f)).marker(1))
    }
}
