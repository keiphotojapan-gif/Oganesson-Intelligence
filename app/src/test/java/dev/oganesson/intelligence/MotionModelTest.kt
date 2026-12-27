package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class MotionModelTest {
    @Test fun springConvergesAndReverses() {
        val s=SpringValue(); repeat(60){s.step(1f,1f/60,180f)}
        assertEquals(1f,s.value,.002f)
        repeat(60){s.step(0f,1f/60,180f)}
        assertEquals(0f,s.value,.002f)
    }
    @Test fun motionStateRespondsAndResets() {
        val e=OganessonMotionEngine(); e.transition(OgState.RECORDING); e.setAudio(1f)
        var f=e.step(1f/60);repeat(60){f=e.step(1f/60)}
        assertTrue(f.visibility>.98f);assertTrue(f.audio>.98f)
        e.transition(OgState.FOLLOW_UP);repeat(60){f=e.step(1f/60)}
        assertTrue(f.morph>.98f);assertTrue(f.audio<.02f)
        e.transition(OgState.DISMISSING);repeat(60){f=e.step(1f/60)}
        assertTrue(f.visibility<.02f)
        e.reset();assertEquals(OgState.IDLE,e.state)
    }
    @Test fun reducedMotionSuppressesAudio() {
        val e=OganessonMotionEngine();e.settings=MotionSettings(reduceMotion=true);e.transition(OgState.RECORDING);e.setAudio(1f)
        assertEquals(0f,e.step(.016f).audio,0f)
    }
    @Test fun stylesAreDistinct() {
        val e=OganessonMotionEngine(); e.settings=MotionSettings(style=MotionStyle.EDGE,reduceMotion=true);e.transition(OgState.LISTENING)
        assertEquals(1f,e.step(.016f).orb,0f)
        e.settings=e.settings.copy(style=MotionStyle.ORB);assertEquals(0f,e.step(.016f).edge,0f)
    }
}
