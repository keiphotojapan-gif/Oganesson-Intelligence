package dev.oganesson.intelligence

import kotlin.math.max
import kotlin.math.min

/** A bounded horizontal sensor mask. There is no neck, shoulder or connection to the panel. */
data class CameraCover(val left:Float,val top:Float,val right:Float,val bottom:Float,val detected:Boolean)
object CameraCoverGeometry {
    fun calculate(
        camera:CameraBox?,anchorX:Float,anchorY:Float,
        density:Float,viewportWidth:Float,viewportHeight:Float
    ):CameraCover? {
        if(viewportWidth<=0f||viewportHeight<=0f)return null
        val d=density.coerceAtLeast(.1f)
        val c=camera?.takeIf{it.width>0f&&it.height>0f}
        val cx=c?.centerX?:anchorX
        val cy=c?.centerY?:anchorY
        if(cx<0f||cx>viewportWidth||cy<0f||cy>viewportHeight)return null
        // Some cutout rectangles start at y=0. Limit height independently of the panel.
        // Never extrapolate a missing cutout into a tall black region.
        val h=max(24*d,min(36*d,(c?.height?:20*d)+4*d)).coerceAtMost(viewportHeight)
        val w=max(2.25f*h,(c?.width?:18*d)+12*d).coerceAtMost(viewportWidth)
        val left=(cx-w/2).coerceIn(0f,viewportWidth-w)
        val top=(cy-h/2).coerceIn(0f,viewportHeight-h)
        return CameraCover(left,top,left+w,top+h,c!=null)
    }
}
