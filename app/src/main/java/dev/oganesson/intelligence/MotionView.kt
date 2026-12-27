package dev.oganesson.intelligence

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import kotlin.math.*

/** Camera-anchored, single-surface optical renderer. No screenshot or background texture sampling. */
class MotionView(context: Context) : View(context) {
    private val engine = OganessonMotionEngine()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val shader = runCatching { RuntimeShader(PrismShader.SOURCE) }.getOrNull()
    private var gpuFailed = false
    private var last = 0L
    private var running = false
    private var fpsTime = 0L
    private var frameCount = 0
    private var safeTop = 0f
    private var safeLeft = 0f
    private var safeRight = 0f
    private val hole = RectF()
    private val panel = RectF()
    private val compact = RectF()
    private val shape = RectF()
    private val raster = RectF()
    private val d = resources.displayMetrics.density
    var onDiagnostics: ((String) -> Unit)? = null
    var settings: MotionSettings
        get() = engine.settings
        set(value) { engine.settings = value; invalidate() }
    val rendererName: String get() = if(shader == null || gpuFailed) "Prism Canvas" else "Prism AGSL"
    fun state(next: OgState) { engine.transition(next); running = true; invalidate() }
    fun amplitude(value: Float) { engine.setAudio(value) }
    fun panelBounds(rect: RectF) { if(panel!=rect){panel.set(rect);invalidate()} }
    fun halt() { running=false; engine.reset(); last=0L; fpsTime=0L; frameCount=0; invalidate() }
    fun geometry(insets: WindowInsets) {
        val s=insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        safeTop=s.top.toFloat(); safeLeft=s.left.toFloat(); safeRight=s.right.toFloat()
        val top=insets.displayCutout?.boundingRectTop
        if(top!=null && !top.isEmpty) hole.set(top) else hole.setEmpty()
        invalidate()
    }
    /** Insets are window-relative. Keep the visible body below the safe status area.
     * A tiny black join touches the reported cutout bottom when the geometry permits. */
    fun compactBounds(w: Int = width): RectF {
        val left=safeLeft+10*d; val right=max(left+1f,w-safeRight-10*d)
        val available=right-left
        val ow=min(144*d,available*.66f)
        val oh=min(112*d,ow*.80f)
        val lo=left+ow/2; val hi=max(lo,right-ow/2)
        val cx=(if(hole.isEmpty) (left+right)/2 else hole.centerX()).coerceIn(lo,hi)
        val top=max(safeTop,if(hole.isEmpty)0f else hole.bottom) + if(hole.isEmpty) 5*d else 0f
        compact.set(cx-ow/2,top,cx+ow/2,top+oh)
        return RectF(compact)
    }
    override fun onDetachedFromWindow() { halt(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if(!running || width<=0 || height<=0)return
        val now=SystemClock.elapsedRealtimeNanos()
        val dt=if(last==0L)1f/60 else ((now-last)/1e9).toFloat().coerceIn(.001f,.12f)
        last=now
        val f=engine.step(dt)
        val v=f.visibility; val m=f.morph; val s=settings
        val c=compactBounds()
        val ax=if(hole.isEmpty)c.centerX() else hole.centerX()
        val ay=if(hole.isEmpty)c.top else hole.bottom
        val seedW=if(hole.isEmpty)18*d else min(max(10*d,hole.width()/2+3*d),c.width()/2)
        val seedH=8*d
        val cx=mix(ax,c.centerX(),v); val cy=mix(ay,c.centerY(),v)
        val pulse=1f+(if(s.reduceMotion)0f else .018f*sin(f.phase*1.9f)) + .035f*f.audio
        val hw=mix(seedW,c.width()/2*pulse,v); val hh=mix(seedH,c.height()/2*pulse,v)
        val dest=if(panel.isEmpty)RectF(12*d,safeTop+4*d,width-12*d,safeTop+154*d) else panel
        val x=mix(cx,dest.centerX(),m); val y=mix(cy,dest.centerY(),m)
        val w=max(1f,mix(hw,dest.width()/2,m)); val h=max(1f,mix(hh,dest.height()/2,m))
        shape.set(x-w,y-h,x+w,y+h)
        // Keep physical cutout pixels and status icons untouched; only join the lower edge.
        val join=if(hole.isEmpty || abs(ax-c.centerX())>c.width()*.37f)0f else (1f-m)*v
        val edge=when(s.style){MotionStyle.ORB->0f;MotionStyle.FUSION->.018f;MotionStyle.EDGE->.055f}*f.edge*v*s.strength
        if(edge>.001f) {
            paint.shader=null;paint.style=Paint.Style.STROKE;paint.strokeWidth=2*d
            paint.color=Color.argb((edge*255).roundToInt(),230,235,244)
            canvas.drawRoundRect(RectF(2*d,2*d,width-2*d,height-2*d),24*d,24*d,paint)
            paint.style=Paint.Style.FILL
        }
        raster.set(min(shape.left,ax-16*d)-25*d,min(shape.top,ay)-20*d,max(shape.right,ax+16*d)+25*d,shape.bottom+32*d)
        raster.intersect(0f,0f,width.toFloat(),height.toFloat())
        if(shader!=null && !gpuFailed && canvas.isHardwareAccelerated) {
            try {
                shader.setFloatUniform("uShape",x,y,w,h)
                shader.setFloatUniform("uAnchor",ax,ay,seedW,join)
                shader.setFloatUniform("uDp",d)
                shader.setFloatUniform("uTime",f.phase)
                shader.setFloatUniform("uAudio",f.audio)
                shader.setFloatUniform("uVisibility",v)
                shader.setFloatUniform("uMorph",m)
                shader.setFloatUniform("uStrength",s.strength)
                shader.setFloatUniform("uSpread",s.spread)
                shader.setFloatUniform("uGlass",s.glass)
                shader.setFloatUniform("uSafeTop",safeTop)
                paint.color=Color.WHITE;paint.alpha=255;paint.shader=shader
                canvas.drawRect(raster,paint)
                paint.shader=null
            } catch(_:Exception) { gpuFailed=true;paint.shader=null;fallback(canvas,shape,f,m,v) }
        } else fallback(canvas,shape,f,m,v)
        frameCount++;if(fpsTime==0L)fpsTime=now
        if(now-fpsTime>=1_000_000_000L){
            val fps=frameCount*1e9/(now-fpsTime)
            onDiagnostics?.invoke("${rendererName} | ${fps.roundToInt()} fps | ${(1000/fps).roundToInt()} ms | RMS ${(f.audio*100).roundToInt()}%")
            fpsTime=now;frameCount=0
        }
        if(engine.state in setOf(OgState.DISMISSING,OgState.CANCELLED,OgState.IDLE)&&v<.008f){halt();return}
        if(isShown && isAttachedToWindow && running) {
            if(s.reduceMotion || s.powerSaving)postInvalidateDelayed(33L) else postInvalidateOnAnimation()
        }
    }
    private fun fallback(canvas:Canvas,b:RectF,f:MotionFrame,m:Float,v:Float) {
        val r=min(b.height()/2,mix(b.height()*.47f,31*d,m))
        paint.style=Paint.Style.FILL;paint.shader=null
        path.reset();path.addRoundRect(b,r,r,Path.Direction.CW)
        canvas.save();canvas.clipPath(path)
        val top=Color.argb(255,3,3,4)
        val middle=if(m>.5f)Color.argb(242,18,19,23) else Color.argb(195,98,102,111)
        val bottom=if(m>.5f)Color.argb(211,39,40,46) else Color.argb(238,246,246,248)
        paint.color=Color.WHITE;paint.shader=LinearGradient(b.centerX(),b.top,b.centerX(),b.bottom,intArrayOf(top,middle,bottom),floatArrayOf(0f,.57f,1f),Shader.TileMode.CLAMP);paint.alpha=(v*255).roundToInt();canvas.drawRect(b,paint)
        paint.shader=null
        val fade=(1f-m)*v*settings.strength
        val amp=(2+f.audio*12)*d
        for(i in -2..2){
            path.reset()
            for(j in 0..36){val u=j/36f;val x=b.left+b.width()*(.12f+.76f*u);val yy=b.centerY()+sin(u*6.283f+f.phase*2.4f)*amp*sin(u*3.14159f)+i*d*1.4f;if(j==0)path.moveTo(x,yy)else path.lineTo(x,yy)}
            paint.style=Paint.Style.STROKE;paint.strokeWidth=(if(i==0)2.8f else 2f)*d
            val rgb=when(i){-2->0xffffb17a.toInt();-1->0xffffe0b0.toInt();0->0xfffcfdff.toInt();1->0xffa6f5ff.toInt();else->0xff91afff.toInt()}
            paint.color=rgb;paint.alpha=(fade*(if(i==0)205 else 105)).roundToInt().coerceIn(0,255);canvas.drawPath(path,paint)
        }
        canvas.restore()
        paint.style=Paint.Style.STROKE;paint.shader=null;paint.strokeWidth=1.1f*d;paint.color=Color.argb((v*115).roundToInt(),245,246,248)
        canvas.drawRoundRect(b,r,r,paint);paint.style=Paint.Style.FILL;paint.alpha=255
    }
    private fun mix(a:Float,b:Float,t:Float)=a+(b-a)*t
}
