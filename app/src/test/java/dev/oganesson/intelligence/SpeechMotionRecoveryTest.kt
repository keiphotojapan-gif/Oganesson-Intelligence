package dev.oganesson.intelligence

import org.junit.Assert.*
import org.junit.Test

class SpeechMotionRecoveryTest {
    @Test fun languageMatchesJapaneseVariantsWithoutChoosingEnglish(){
        assertEquals("ja-JP",SpeechEngine.installedLanguage(listOf("en-US","ja-JP"),"ja-JP"))
        assertEquals("ja",SpeechEngine.installedLanguage(listOf("en-US","ja"),"ja-JP"))
        assertEquals("ja_JP",SpeechEngine.installedLanguage(listOf("ja_JP"),"ja-JP"))
        assertNull(SpeechEngine.installedLanguage(listOf("en-US","zh-CN"),"ja-JP"))
    }
    @Test fun audioAndMorphStayContinuous(){
        val engine=OganessonMotionEngine()
        engine.transition(OgState.INVOKING)
        repeat(30){engine.step(1f/60)}
        engine.transition(OgState.RECORDING);engine.setAudio(.8f)
        val first=engine.step(1f/60)
        assertTrue(first.morph in 0f..1f)
        var last=first
        repeat(60){last=engine.step(1f/60)}
        assertTrue(last.morph>.9f);assertTrue(last.audio>.7f)
        engine.transition(OgState.DISMISSING)
        repeat(60){last=engine.step(1f/60)}
        assertTrue(last.visibility<.05f)
    }
}
