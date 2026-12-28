package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.roundToInt

/** Only a horizontal capsule at the sensor. Never draw a connection to the panel. */
class CameraCoverView(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds=RectF()
    private var cover:CameraCover?=null
    private var opacity=0f
    init { isClickable=false;isFocusable=false;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun present(value:CameraCover?,visibility:Float){
        val a=visibility.coerceIn(0f,1f)
        if(cover==value&&opacity==a)return
        cover=value;opacity=a;invalidate()
    }
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        val c=cover?:return
        if(opacity<=.001f)return
        bounds.set(c.left,c.top,c.right,c.bottom)
        paint.color=Color.BLACK
        paint.alpha=(opacity*255).roundToInt()
        val radius=bounds.height()/2
        canvas.drawRoundRect(bounds,radius,radius,paint)
    }
}
