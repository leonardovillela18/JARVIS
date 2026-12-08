package br.com.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceSupportTest {
    @Test
    fun localRecognizerTakesPriorityEvenWhenSystemIsAuthorized() {
        assertEquals(RecognitionRoute.OnDevice, VoiceSupport(OfflineRecognition.Installed, true).route(true))
        assertEquals(RecognitionRoute.OnDevice, VoiceSupport(OfflineRecognition.ServiceAvailable, false).route(false))
    }

    @Test
    fun fallbackRequiresConsentAndAnAvailableSystemService() {
        assertNull(VoiceSupport(OfflineRecognition.Unavailable, true).route(false))
        assertNull(VoiceSupport(OfflineRecognition.MissingLanguage, false).route(true))
        assertEquals(RecognitionRoute.System, VoiceSupport(OfflineRecognition.MissingLanguage, true).route(true))
    }
}
