package dev.oganesson.intelligence

enum class AssistBackdropStatus {
    NEVER, OFF, SYSTEM_DISABLED, NOT_REQUESTED, WAITING, RECEIVED, NO_IMAGE, TIMEOUT, INCOMPATIBLE
}
object AssistBackdropPolicy {
    fun initial(enabled:Boolean,requested:Boolean,systemDisabled:Boolean):AssistBackdropStatus=when{
        !enabled->AssistBackdropStatus.OFF
        systemDisabled->AssistBackdropStatus.SYSTEM_DISABLED
        !requested->AssistBackdropStatus.NOT_REQUESTED
        else->AssistBackdropStatus.WAITING
    }
    fun matchesDisplay(imageWidth:Int,imageHeight:Int,displayWidth:Int,displayHeight:Int):Boolean{
        if(minOf(imageWidth,imageHeight,displayWidth,displayHeight)<=0)return false
        val imageRatio=imageWidth.toDouble()/imageHeight
        val displayRatio=displayWidth.toDouble()/displayHeight
        return kotlin.math.abs(imageRatio/displayRatio-1.0)<.025
    }
}
