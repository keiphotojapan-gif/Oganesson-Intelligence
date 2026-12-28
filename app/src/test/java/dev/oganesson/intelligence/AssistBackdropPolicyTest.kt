package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class AssistBackdropPolicyTest {
    @Test fun noConsentNeverRequestsImage(){
        assertEquals(AssistBackdropStatus.OFF,AssistBackdropPolicy.initial(false,true,false))
    }
    @Test fun systemRefusalAndMissingFlagAreDistinct(){
        assertEquals(AssistBackdropStatus.SYSTEM_DISABLED,AssistBackdropPolicy.initial(true,true,true))
        assertEquals(AssistBackdropStatus.NOT_REQUESTED,AssistBackdropPolicy.initial(true,false,false))
        assertEquals(AssistBackdropStatus.WAITING,AssistBackdropPolicy.initial(true,true,false))
    }
    @Test fun displayAlignmentAcceptsScaledImagesAndRejectsWrongOrientation(){
        assertTrue(AssistBackdropPolicy.matchesDisplay(720,1600,1080,2400))
        assertFalse(AssistBackdropPolicy.matchesDisplay(2400,1080,1080,2400))
        assertFalse(AssistBackdropPolicy.matchesDisplay(1080,1800,1080,2400))
        assertFalse(AssistBackdropPolicy.matchesDisplay(0,0,1080,2400))
    }
}
