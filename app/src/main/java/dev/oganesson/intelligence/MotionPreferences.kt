package dev.oganesson.intelligence

import android.content.Context

class MotionPreferences(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("og_motion", Context.MODE_PRIVATE)
    fun load() = MotionSettings(
        style = runCatching { MotionStyle.valueOf(p.getString("style", "ORB") ?: "ORB") }.getOrDefault(MotionStyle.ORB),
        strength = p.getFloat("strength",.8f), spread = p.getFloat("spread",.55f), speed = p.getFloat("speed",1f),
        audioResponse = p.getFloat("audioResponse",1f), glass = p.getFloat("glass",.7f),
        reduceMotion = p.getBoolean("reduceMotion",false), powerSaving = p.getBoolean("powerSaving",false),
        haptics = p.getBoolean("haptics",true), localSpeechOnly = p.getBoolean("localSpeechOnly",true), autoListenOnInvoke = p.getBoolean("autoListenOnInvoke",true),
        cameraOffsetX = p.getFloat("cameraOffsetX",0f), cameraOffsetY = p.getFloat("cameraOffsetY",0f),
        assistGlassSnapshot=p.getBoolean("assistGlassWithContextConsentV1",false)
    )
    fun save(s: MotionSettings) { p.edit().putString("style",s.style.name).putFloat("strength",s.strength).putFloat("spread",s.spread).putFloat("speed",s.speed).putFloat("audioResponse",s.audioResponse).putFloat("glass",s.glass).putBoolean("reduceMotion",s.reduceMotion).putBoolean("powerSaving",s.powerSaving).putBoolean("haptics",s.haptics).putBoolean("localSpeechOnly",s.localSpeechOnly).putBoolean("autoListenOnInvoke",s.autoListenOnInvoke).putFloat("cameraOffsetX",s.cameraOffsetX).putFloat("cameraOffsetY",s.cameraOffsetY).putBoolean("assistGlassWithContextConsentV1",s.assistGlassSnapshot).remove("assistGlassSnapshot").apply() }
}
