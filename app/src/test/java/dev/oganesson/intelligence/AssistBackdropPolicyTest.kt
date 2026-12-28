package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class AssistBackdropPolicyTest {
    @Test fun requestFlagsMatchAndroidPublicConstants(){
        assertEquals(android.service.voice.VoiceInteractionSession.SHOW_WITH_ASSIST,AssistBackdropPolicy.ASSIST)
        assertEquals(android.service.voice.VoiceInteractionSession.SHOW_WITH_SCREENSHOT,AssistBackdropPolicy.SCREENSHOT)
    }
    @Test fun noConsentDisablesBoth(){
        assertEquals(0,AssistBackdropPolicy.requestFlags(false))
        assertEquals(3,AssistBackdropPolicy.disabledFlags(false))
        assertEquals(AssistBackdropStatus.OFF,AssistBackdropPolicy.initial(false,3,0))
    }
    @Test fun consentRequestsBoth(){
        assertEquals(3,AssistBackdropPolicy.requestFlags(true))
        assertEquals(0,AssistBackdropPolicy.disabledFlags(true))
        assertEquals(AssistBackdropStatus.WAITING,AssistBackdropPolicy.initial(true,3,0))
    }
    @Test fun screenshotOnlyIsInsufficient(){
        assertEquals(AssistBackdropStatus.CONTEXT_NOT_REQUESTED,AssistBackdropPolicy.initial(true,2,0))
        assertEquals(AssistBackdropStatus.NOT_REQUESTED,AssistBackdropPolicy.initial(true,1,0))
    }
    @Test fun systemRestrictionsAreRespected(){
        assertEquals(AssistBackdropStatus.SYSTEM_DISABLED,AssistBackdropPolicy.initial(true,3,2))
        assertEquals(AssistBackdropStatus.CONTEXT_DISABLED,AssistBackdropPolicy.initial(true,3,1))
        assertEquals(AssistBackdropStatus.SYSTEM_DISABLED,AssistBackdropPolicy.initial(true,3,3))
    }
    @Test fun displayAlignmentAcceptsScaledImagesAndRejectsWrongOrientation(){
        assertTrue(AssistBackdropPolicy.matchesDisplay(720,1600,1080,2400))
        assertFalse(AssistBackdropPolicy.matchesDisplay(2400,1080,1080,2400))
        assertFalse(AssistBackdropPolicy.matchesDisplay(1080,1800,1080,2400))
        assertFalse(AssistBackdropPolicy.matchesDisplay(0,0,1080,2400))
    }
}
