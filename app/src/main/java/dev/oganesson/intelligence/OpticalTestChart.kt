package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.roundToInt

/** A local calibration bitmap (not a screenshot). Both background and lens sample it. */
class OpticalTestChart(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds=RectF()
    private val location=IntArray(2)
    private var image:Bitmap?=null
    private var displayW=0
    private var displayH=0
    init {isClickable=false;isFocusable=false;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    fun source(w:Int,h:Int):Bitmap?{
        if(w<=0||h<=0)return null
        if(image!=null&&displayW==w&&displayH==h)return image
        val scale=minOf(1f,1600f/maxOf(w,h))
        val bw=(w*scale).roundToInt().coerceAtLeast(1)
        val bh=(h*scale).roundToInt().coerceAtLeast(1)
        val bitmap=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val step=(24f*resources.displayMetrics.density*scale).coerceAtLeast(5f)
        val brush=Paint()
        for(y in 0..(bh/step).toInt())for(x in 0..(bw/step).toInt()){
            brush.color=if((x+y)%2==0)0xff273744.toInt() else 0xff8594a0.toInt()
            canvas.drawRect(x*step,y*step,(x+1)*step,(y+1)*step,brush)
        }
        brush.color=Color.WHITE;brush.strokeWidth=(scale*2f).coerceAtLeast(1f)
        for(x in 0..(bw/step).toInt())canvas.drawLine(x*step,0f,x*step,bh.toFloat(),brush)
        for(y in 0..(bh/step).toInt())canvas.drawLine(0f,y*step,bw.toFloat(),y*step,brush)
        image=bitmap;displayW=w;displayH=h;invalidate()
        return bitmap
    }
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        val bitmap=image?:return
        getLocationOnScreen(location)
        bounds.set(-location[0].toFloat(),-location[1].toFloat(),displayW-location[0].toFloat(),displayH-location[1].toFloat())
        canvas.drawBitmap(bitmap,null,bounds,paint)
    }
    override fun onDetachedFromWindow(){image=null;displayW=0;displayH=0;super.onDetachedFromWindow()}
}
