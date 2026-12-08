package br.com.jarvis.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakePhraseTest {
    @Test
    fun acceptsSimilarTimingButRejectsDifferentAcousticPatterns() {
        val examples = listOf(phrase(40), phrase(45), phrase(50))
        val model = WakePhrase.enroll(examples)
        assertNotNull(model)
        assertTrue(model!!.matches(phrase(55)))
        assertFalse(model.matches(phrase(45).reversed()))
        assertFalse(model.matches(phrase(95)))
    }

    @Test
    fun rejectsInconsistentEnrollment() {
        assertNull(WakePhrase.enroll(listOf(phrase(40), phrase(50), phrase(42).reversed())))
    }

    private fun phrase(length: Int) = List(length) { frame ->
        if (frame < length / 2) floatArrayOf(1f, -1f) else floatArrayOf(-1f, 1f)
    }
}
