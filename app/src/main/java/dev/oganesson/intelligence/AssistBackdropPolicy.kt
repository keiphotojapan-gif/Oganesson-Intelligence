package dev.oganesson.intelligence

enum class AssistBackdropStatus {
    NEVER, OFF, SYSTEM_DISABLED, CONTEXT_DISABLED, NOT_REQUESTED, CONTEXT_NOT_REQUESTED,
    WAITING, RECEIVED, NO_IMAGE, TIMEOUT, INCOMPATIBLE, ACTIVITY_FALLBACK
}
object AssistBackdropPolicy {
    // Android's public SHOW_WITH_ASSIST and SHOW_WITH_SCREENSHOT are 1 and 2.
    // Keep this policy independent of android.jar so unit tests run on the JVM.
    const val ASSIST=1
    const val SCREENSHOT=2
    const val BOTH=ASSIST or SCREENSHOT

    fun requestFlags(consented:Boolean):Int=if(consented)BOTH else 0
    fun disabledFlags(consented:Boolean):Int=if(consented)0 else BOTH

    fun initial(enabled:Boolean,requestedFlags:Int,userDisabledFlags:Int):AssistBackdropStatus=when{
        !enabled->AssistBackdropStatus.OFF
        userDisabledFlags and SCREENSHOT != 0->AssistBackdropStatus.SYSTEM_DISABLED
        userDisabledFlags and ASSIST != 0->AssistBackdropStatus.CONTEXT_DISABLED
        requestedFlags and SCREENSHOT == 0->AssistBackdropStatus.NOT_REQUESTED
        requestedFlags and ASSIST == 0->AssistBackdropStatus.CONTEXT_NOT_REQUESTED
        else->AssistBackdropStatus.WAITING
    }
    fun matchesDisplay(imageWidth:Int,imageHeight:Int,displayWidth:Int,displayHeight:Int):Boolean{
        if(minOf(imageWidth,imageHeight,displayWidth,displayHeight)<=0)return false
        val imageRatio=imageWidth.toDouble()/imageHeight
        val displayRatio=displayWidth.toDouble()/displayHeight
        return kotlin.math.abs(imageRatio/displayRatio-1.0)<.025
    }
}
