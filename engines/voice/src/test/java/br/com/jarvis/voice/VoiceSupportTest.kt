package br.com.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSupportTest {
    @Test
    fun localRecognizerIsTheDefault() {
        assertEquals(RecognitionRoute.OnDevice, VoiceSupport(OfflineRecognition.Installed, true).route(false))
        assertEquals(RecognitionRoute.OnDevice, VoiceSupport(OfflineRecognition.ServiceAvailable, false).route(false))
    }

    @Test
    fun fallbackRequiresConsentAndAnAvailableSystemService() {
        assertNull(VoiceSupport(OfflineRecognition.Unavailable, true).route(false))
        assertNull(VoiceSupport(OfflineRecognition.MissingLanguage, false).route(true))
        assertEquals(RecognitionRoute.System, VoiceSupport(OfflineRecognition.MissingLanguage, true).route(true))
    }

    @Test
    fun explicitSystemChoiceWorksEvenWithAnAvailableLocalRecognizer() {
        val support = VoiceSupport(OfflineRecognition.Installed, true)
        assertEquals(RecognitionRoute.System, support.route(true))
        assertEquals(RecognitionRoute.OnDevice, support.copy(systemAvailable = false).route(true))
    }

    @Test
    fun permissionAndCaptureFailuresDoNotTriggerTheAlternative() {
        assertFalse(VoiceFailure.Permission.allowsAlternative)
        assertFalse(VoiceFailure.Audio.allowsAlternative)
        assertFalse(VoiceFailure.NoSpeech.allowsAlternative)
        assertTrue(VoiceFailure.Disconnected.allowsAlternative)
        assertTrue(VoiceFailure.Network.allowsAlternative)
    }
}
