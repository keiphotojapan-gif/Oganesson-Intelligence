package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

/** Noninteractive black camera cap; the actual physical lens is not a display pixel.
 * The narrow shoulder meets the body below the system status icons, without hiding
 * SystemUI or the Android microphone/camera privacy indicators. */
class CameraCoverView(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val path=Path()
    private var cover:CameraCover?=null
    private var visibilityAmount=0f
    private val d=resources.displayMetrics.density
    init { isClickable=false;isFocusable=false;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun present(value:CameraCover?,visibility:Float) {
        val v=visibility.coerceIn(0f,1f)
        if(cover==value&&visibilityAmount==v)return
        cover=value;visibilityAmount=v;invalidate()
    }
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        val c=cover?:return
        if(visibilityAmount<=.001f)return
        val r=min(5*d,min((c.right-c.left)*.25f,(c.solidBottom-c.top)*.5f)).coerceAtLeast(0f)
        val transition=c.bottom-c.solidBottom
        path.reset()
        path.moveTo(c.left+r,c.top)
        path.lineTo(c.right-r,c.top)
        path.quadTo(c.right,c.top,c.right,c.top+r)
        path.lineTo(c.right,c.solidBottom)
        path.cubicTo(c.right,c.solidBottom+transition*.65f,c.joinRight,c.bottom-transition*.4f,c.joinRight,c.bottom)
        path.lineTo(c.joinLeft,c.bottom)
        path.cubicTo(c.joinLeft,c.bottom-transition*.4f,c.left,c.solidBottom+transition*.65f,c.left,c.solidBottom)
        path.lineTo(c.left,c.top+r)
        path.quadTo(c.left,c.top,c.left+r,c.top)
        path.close()
        // Fully opaque over the reported sensor rectangle at rest. Fade only the
        // final shoulder INSIDE the material so the two states remain connected.
        val stop=((c.solidBottom-c.top)/(c.bottom-c.top)).coerceIn(0f,.999f)
        paint.color=Color.WHITE
        paint.shader=LinearGradient(0f,c.top,0f,c.bottom,
            intArrayOf(Color.BLACK,Color.BLACK,Color.TRANSPARENT),
            floatArrayOf(0f,stop,1f),Shader.TileMode.CLAMP)
        paint.alpha=if(visibilityAmount>.985f)255 else (visibilityAmount*255).roundToInt()
        canvas.drawPath(path,paint)
        paint.shader=null;paint.alpha=255
    }
}
