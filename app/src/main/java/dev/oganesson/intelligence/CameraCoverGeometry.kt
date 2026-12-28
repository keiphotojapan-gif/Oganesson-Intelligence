package dev.oganesson.intelligence

import kotlin.math.max
import kotlin.math.min

/** Camera cover uses display-local coordinates, not the panel's safe text inset. */
data class CameraCover(
    val left:Float,val top:Float,val right:Float,val solidBottom:Float,
    val joinLeft:Float,val joinRight:Float,val bottom:Float,val detected:Boolean
)
object CameraCoverGeometry {
    fun calculate(
        body:CameraBox,camera:CameraBox?,anchorX:Float,anchorY:Float,
        density:Float,viewportWidth:Float,viewportHeight:Float
    ):CameraCover? {
        if(viewportWidth<=0f||viewportHeight<=0f)return null
        val d=density.coerceAtLeast(.1f)
        // The neutral center anchor is only a visual fallback; never report a
        // camera as detected when Android has not supplied its cutout.
        val c=camera?:CameraBox(anchorX-9*d,anchorY-6*d,anchorX+9*d,anchorY+6*d)
        if(c.bottom<=0f||c.top>=viewportHeight||c.right<=0f||c.left>=viewportWidth)return null
        val left=(c.left-9*d).coerceIn(0f,viewportWidth)
        val right=(c.right+9*d).coerceIn(left,viewportWidth)
        val top=(c.top-5*d).coerceIn(0f,viewportHeight)
        val solidBottom=(c.bottom+4*d).coerceIn(top,viewportHeight)
        val bottom=max(solidBottom+8*d,body.top+14*d).coerceIn(solidBottom,viewportHeight)
        val half=min(max(1f,(right-left)*.67f),max(1f,body.width/2))
        val joinX=c.centerX.coerceIn(body.left+half, max(body.left+half,body.right-half))
        val joinLeft=(joinX-half).coerceIn(0f,viewportWidth)
        val joinRight=(joinX+half).coerceIn(joinLeft,viewportWidth)
        if(right<=left||bottom<=top)return null
        return CameraCover(left,top,right,solidBottom,joinLeft,joinRight,bottom,camera!=null)
    }
}
