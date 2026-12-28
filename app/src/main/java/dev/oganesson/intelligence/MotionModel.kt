package dev.oganesson.intelligence

import kotlin.math.exp
import kotlin.math.sqrt

enum class MotionStyle { FUSION, ORB, EDGE }
enum class OgState { IDLE, INVOKING, LISTENING, RECORDING, TRANSCRIBING, THINKING, STREAMING, SPEAKING, FOLLOW_UP, TYPING, EXPANDING, MINIMIZING, SUCCESS, ERROR, CANCELLED, DISMISSING }

data class MotionSettings(
    val style: MotionStyle = MotionStyle.ORB,
    val strength: Float = .8f,
    val spread: Float = .55f,
    val speed: Float = 1f,
    val audioResponse: Float = 1f,
    val glass: Float = .7f,
    val reduceMotion: Boolean = false,
    val powerSaving: Boolean = false,
    val haptics: Boolean = true,
    val localSpeechOnly: Boolean = true,
    val autoListenOnInvoke: Boolean = true,
    val cameraOffsetX: Float = 0f,
    val cameraOffsetY: Float = 0f,
    val assistGlassSnapshot:Boolean = false
)

class SpringValue(initial: Float = 0f) {
    var value = initial; private set
    var velocity = 0f; private set
    fun snap(target: Float) { value = target; velocity = 0f }
    // Analytic critically damped spring: stable even when frames are dropped.
    fun step(target: Float, dt: Float, stiffness: Float): Float {
        val h = dt.coerceIn(0f, .12f)
        val w = sqrt(stiffness.coerceAtLeast(1f))
        val offset = value - target
        val v = velocity + w * offset
        val e = exp(-w * h)
        value = target + (offset + v * h) * e
        velocity = (velocity - w * v * h) * e
        return value
    }
}

data class MotionFrame(val visibility: Float, val morph: Float, val audio: Float, val phase: Float, val edge: Float, val orb: Float)

class OganessonMotionEngine {
    var state = OgState.IDLE; private set
    var settings = MotionSettings()
    private val visibility = SpringValue()
    private val morph = SpringValue()
    private val audio = SpringValue()
    private val edge = SpringValue()
    private val orb = SpringValue()
    private var phase = 0f
    private var level = 0f
    fun transition(next: OgState) { state = next }
    fun setAudio(level: Float) { this.level = level.coerceIn(0f, 1f) }
    fun step(dt: Float): MotionFrame {
        val active = state != OgState.IDLE && state != OgState.DISMISSING && state != OgState.CANCELLED
        val panel = state in setOf(OgState.RECORDING, OgState.TRANSCRIBING, OgState.THINKING, OgState.STREAMING, OgState.FOLLOW_UP, OgState.TYPING, OgState.SPEAKING, OgState.EXPANDING, OgState.SUCCESS, OgState.ERROR)
        val k = 180f * settings.speed.coerceIn(.5f, 2f) * settings.speed.coerceIn(.5f, 2f)
        val a = if (state == OgState.RECORDING || state == OgState.SPEAKING) (level * settings.audioResponse).coerceIn(0f,1f) else 0f
        val edgeTarget = when (settings.style) { MotionStyle.ORB -> 0f; MotionStyle.EDGE -> 1f; MotionStyle.FUSION -> if(state == OgState.INVOKING) .95f else .38f }
        val orbTarget = 1f // All styles retain the camera-anchored prism.
        if (settings.reduceMotion) {
            visibility.snap(if(active) 1f else 0f); morph.snap(if(panel) 1f else 0f)
            audio.snap(0f); edge.snap(edgeTarget * .35f); orb.snap(orbTarget)
        } else {
            visibility.step(if(active) 1f else 0f, dt, k)
            morph.step(if(panel) 1f else 0f, dt, k * .8f)
            audio.step(a, dt, if(a > audio.value) 650f else 150f)
            edge.step(edgeTarget, dt, k); orb.step(orbTarget, dt, k)
            phase = (phase + dt.coerceIn(0f,.12f) * settings.speed) % 1000f
        }
        return MotionFrame(visibility.value.coerceIn(0f,1f),morph.value.coerceIn(0f,1f),audio.value.coerceIn(0f,1f),phase,edge.value.coerceIn(0f,1f),orb.value.coerceIn(0f,1f))
    }
    fun reset() { state = OgState.IDLE; level = 0f; visibility.snap(0f); morph.snap(0f); audio.snap(0f); edge.snap(0f); orb.snap(0f) }
}
