import dev.oganesson.intelligence.*
import kotlin.math.abs
fun main(){
    val spring=SpringValue();repeat(60){spring.step(1f,1f/60,180f)};check(abs(spring.value-1f)<.002f)
    repeat(60){spring.step(0f,1f/60,180f)};check(abs(spring.value)<.002f)
    val engine=OganessonMotionEngine(); engine.transition(OgState.RECORDING);engine.setAudio(1f)
    var f=engine.step(.016f);repeat(60){f=engine.step(.016f)};check(f.visibility>.98f && f.audio>.98f)
    engine.transition(OgState.FOLLOW_UP);repeat(60){f=engine.step(.016f)};check(f.morph>.98f && f.audio<.02f)
    engine.transition(OgState.DISMISSING);repeat(60){f=engine.step(.016f)};check(f.visibility<.02f)
    engine.settings=MotionSettings(reduceMotion=true,style=MotionStyle.EDGE);engine.transition(OgState.RECORDING);engine.setAudio(1f);f=engine.step(.016f);check(f.audio==0f&&f.orb==0f)
    engine.settings=engine.settings.copy(style=MotionStyle.ORB);check(engine.step(.016f).edge==0f)
    engine.reset();check(engine.state==OgState.IDLE)
    println("PASS: spring reversal, real-valued audio response, panel morph, dismissal, reduced motion, motion styles, reset")
}
