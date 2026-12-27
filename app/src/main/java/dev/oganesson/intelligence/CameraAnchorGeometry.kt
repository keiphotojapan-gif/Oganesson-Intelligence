package dev.oganesson.intelligence

import kotlin.math.max
import kotlin.math.min

/** Coordinates are physical pixels in the current display's logical orientation. */
data class CameraBox(val left:Float,val top:Float,val right:Float,val bottom:Float) {
    val width get()=right-left
    val height get()=bottom-top
    val centerX get()=(left+right)/2f
    val centerY get()=(top+bottom)/2f
}
data class PrismPlacement(val body:CameraBox,val anchorX:Float,val anchorY:Float,val detected:Boolean,val clipped:Boolean)

object CameraAnchorGeometry {
    fun place(
        widthPx:Int,density:Float,originX:Float,originY:Float,
        cutoutOnScreen:CameraBox?,safeLeft:Float,safeRight:Float,
        offsetXDp:Float=0f,offsetYDp:Float=0f
    ):PrismPlacement {
        val d=density.coerceAtLeast(.1f)
        val left=(safeLeft+4*d).coerceIn(0f,max(0f,widthPx-1f))
        val right=(widthPx-safeRight-4*d).coerceIn(left+1f,max(left+1f,widthPx.toFloat()))
        val available=right-left
        val w=min(144*d,available*.66f)
        val h=min(112*d,w*.80f)
        val camera=cutoutOnScreen?.takeIf{it.width>0&&it.height>0}
        val targetX=(camera?.centerX?.minus(originX) ?: ((left+right)/2f))+offsetXDp*d
        val x=targetX.coerceIn(left+w/2f,right-w/2f)
        // Optical top is intentionally NOT the safe status bar bottom.
        // With a real hole, the upper black cap begins just above its top.
        // If the OEM withholds geometry, use a top-centered neutral fallback.
        val desiredTop=(camera?.top?.minus(5*d) ?: 2*d)+offsetYDp*d-originY
        val top=desiredTop.coerceAtLeast(0f)
        val ay=(camera?.centerY?.minus(originY) ?: (16*d-originY))+offsetYDp*d
        return PrismPlacement(
            CameraBox(x-w/2f,top,x+w/2f,top+h),
            targetX.coerceIn(0f,max(0f,widthPx.toFloat())),
            ay.coerceIn(0f,top+h*.45f),
            camera!=null,desiredTop<-.5f
        )
    }
}
