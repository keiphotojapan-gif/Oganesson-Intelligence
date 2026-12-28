package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.view.PixelCopy
import android.view.View
import android.view.Window
import kotlin.math.roundToInt

/** Only the Window owned by LauncherActivity is copied. This is not screen capture
 * and does not request MediaProjection, AssistStructure or another app's pixels. */
internal object HomeBackdropCapture {
    private const val MAX_DIMENSION=2000
    data class Result(val bitmap:Bitmap?,val status:String)
    @Suppress("DEPRECATION")
    fun request(window:Window,content:View,handler:Handler,done:(Result)->Unit){
        if(!content.isAttachedToWindow||content.width<=0||content.height<=0){
            done(Result(null,"not_ready"));return
        }
        val display=content.display
        if(display==null){done(Result(null,"no_display"));return}
        val size=Point()
        display.getRealSize(size)
        if(size.x<=0||size.y<=0){done(Result(null,"no_display"));return}
        val screen=IntArray(2);val local=IntArray(2)
        content.getLocationOnScreen(screen);content.getLocationInWindow(local)
        val w=content.width;val h=content.height
        // Reject multi-window or off-display layouts rather than claim alignment.
        if(w<size.x*.85f||h<size.y*.75f||screen[0]<-2||screen[1]<-2||
            screen[0]+w>size.x+2||screen[1]+h>size.y+2){
            done(Result(null,"window_geometry"));return
        }
        val scale=minOf(1f,MAX_DIMENSION.toFloat()/maxOf(size.x,size.y))
        val dw=(size.x*scale).roundToInt().coerceAtLeast(1)
        val dh=(size.y*scale).roundToInt().coerceAtLeast(1)
        val bw=(w*scale).roundToInt().coerceAtLeast(1)
        val bh=(h*scale).roundToInt().coerceAtLeast(1)
        val pixels=runCatching{Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888)}.getOrNull()
        if(pixels==null){done(Result(null,"allocation"));return}
        val source=Rect(local[0],local[1],local[0]+w,local[1]+h)
        try{
            PixelCopy.request(window,source,pixels,{code->
                if(code!=PixelCopy.SUCCESS){
                    pixels.recycle();done(Result(null,"pixelcopy_"+code));return@request
                }
                if(screen[0]==0&&screen[1]==0&&bw==dw&&bh==dh){
                    done(Result(pixels,"captured"));return@request
                }
                val aligned=runCatching{
                    Bitmap.createBitmap(dw,dh,Bitmap.Config.ARGB_8888).also{full->
                        val canvas=Canvas(full);canvas.drawColor(Color.BLACK)
                        val sx=dw.toFloat()/size.x;val sy=dh.toFloat()/size.y
                        canvas.drawBitmap(pixels,null,RectF(screen[0]*sx,screen[1]*sy,
                            (screen[0]+w)*sx,(screen[1]+h)*sy),Paint(Paint.FILTER_BITMAP_FLAG))
                    }
                }.getOrNull()
                pixels.recycle()
                done(Result(aligned,if(aligned!=null)"captured" else "allocation"))
            },handler)
        }catch(_:Exception){
            pixels.recycle();done(Result(null,"request_failed"))
        }
    }
}

/** Only a fixed diagnostic code is persisted, never copied pixels. */
object HomeOpticsStatus {
    private fun prefs(c:Context)=c.applicationContext.getSharedPreferences("og_home_optics",Context.MODE_PRIVATE)
    fun set(c:Context,status:String){prefs(c).edit().putString("status",status).apply()}
    fun label(c:Context):String=when(val code=prefs(c).getString("status","never")){
        "never"->"未実行"
        "captured"->"自分のホーム画像を取得済み（GPU描画は別途確認）"
        "window_geometry"->"画面座標の不一致"
        "not_ready","no_display"->"ホーム描画の準備が未完了"
        else->"取得できませんでした ($code)"
    }
}
