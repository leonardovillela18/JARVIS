package br.com.jarvis.memory

import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryPolicyTest {
    private val now = 1000L

    @Test
    fun ranksAccentInsensitiveTitleMatchesAboveBodyMatchesAndCapsResults() {
        val entries = listOf(
            item("Contexto", "Projeto elétrico", time = 900),
            item("Projeto elétrico", "Painel do laboratório", time = 300),
            item("Projeto auxiliar", "Nada", time = 200),
            item("Projeto adicional", "Nada", time = 100),
            item("Outro", "Agenda"),
        )
        val selected = MemoryPolicy.select("Qual é meu projeto eletrico?", entries, now)
        assertEquals(3, selected.size)
        assertEquals("Projeto elétrico", selected.first().title)
        assertTrue(selected.none { it.title == "Outro" })
    }

    @Test
    fun excludesPrivateDisabledExpiredAndCredentialEntries() {
        val entries = listOf(
            item("Projeto privado", "Segredo", kind = MemoryKind.Authorized),
            item("Projeto antigo", "Expirado", kind = MemoryKind.ShortTerm, expires = now),
            item("Projeto desativado", "Oculto", recall = false),
            item("Projeto conversa", "Histórico", kind = MemoryKind.Conversation),
            item("Projeto login", "senha: exemplo"),
            item("Projeto atual", "Liberado", kind = MemoryKind.Preference),
        )
        assertEquals(listOf(MemoryMatch("Projeto atual", "Liberado")), MemoryPolicy.select("projeto", entries, now))
        assertTrue(MemoryPolicy.select("voce pode", entries, now).isEmpty())
    }

    @Test
    fun credentialDetectionCoversCommonMarkersButAllowsOrdinaryFacts() {
        assertTrue(MemoryPolicy.likelyCredential("Minha senha é teste"))
        assertTrue(MemoryPolicy.likelyCredential("Authorization: Bearer abc123"))
        assertTrue(MemoryPolicy.likelyCredential("eyJabc.xyz-0.sig_1"))
        assertFalse(MemoryPolicy.likelyCredential("Nome preferido", "Marcos"))
    }

    @Test
    fun encryptsWithFreshIvAndRejectsChangedAuthenticatedMetadata() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = MemoryCipher { key }
        val content = "Preferência pessoal".toByteArray()
        val first = cipher.encrypt("record-1", content)
        val second = cipher.encrypt("record-1", content)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(content, cipher.decrypt("record-1", first))
        assertThrows(GeneralSecurityException::class.java) { cipher.decrypt("record-2", first) }
        first[first.lastIndex] = (first.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { cipher.decrypt("record-1", first) }
    }

    private fun item(
        title: String, text: String, time: Long = 100, kind: MemoryKind = MemoryKind.LongTerm,
        recall: Boolean = true, expires: Long? = null,
    ) = MemoryItem(title, kind, title, text, time, recall, expires)
}
