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
    private var cameraOnScreen: CameraBox? = null
    private var cameraSource = "fallback"
    private var deliveredInsets: WindowInsets? = null
    private val screenOrigin = IntArray(2)
    private val windowOrigin = IntArray(2)
    private var originX = 0f
    private var originY = 0f
    private val displaySize=Point()
    private var screenWidth=0
    private var screenHeight=0
    private val panel = RectF()
    private val compact = RectF()
    private val shape = RectF()
    private val raster = RectF()
    private val d = resources.displayMetrics.density
    var onDiagnostics: ((String) -> Unit)? = null
    var onGlassFrame: ((GlassMotionFrame?)->Boolean)? = null
    private var glassActive=false
    var glassSource:()->String={"local optics"}
    var settings: MotionSettings
        get() = engine.settings
        set(value) { engine.settings = value; invalidate() }
    val rendererName: String get() = if(glassActive)"Backdrop submitted: ${glassSource()}" else if(shader == null || gpuFailed) "Prism Canvas" else "Prism AGSL"
    fun state(next: OgState) { engine.transition(next); running = true; invalidate() }
    fun amplitude(value: Float) { engine.setAudio(value) }
    fun panelBounds(rect: RectF) { if(panel!=rect){panel.set(rect);invalidate()} }
    fun halt() { onGlassFrame?.invoke(null);glassActive=false;running=false; engine.reset(); last=0L; fpsTime=0L; frameCount=0; invalidate() }
    fun geometry(insets: WindowInsets) {
        deliveredInsets=insets
        refreshGeometry()
    }
    /** Display cutout rectangles are independent of an assistant window's consumed insets.
     * Root-window insets are a secondary source and are translated into display coordinates. */
    fun refreshGeometry():Boolean {
        if(!isAttachedToWindow || width<=0)return false
        getLocationOnScreen(screenOrigin)
        getLocationInWindow(windowOrigin)
        @Suppress("DEPRECATION")
        val size=runCatching { display?.getRealSize(displaySize);displaySize }.getOrNull()
        screenWidth=size?.x?.takeIf{it>0}?:width
        screenHeight=size?.y?.takeIf{it>0}?:height
        val nx=screenOrigin[0].toFloat()
        val ny=screenOrigin[1].toFloat()
        val root=rootWindowInsets ?: deliveredInsets
        val safe=root?.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val displayTop=runCatching { display?.cutout?.boundingRectTop }.getOrNull()?.takeUnless{it.isEmpty}
        val windowTop=root?.displayCutout?.boundingRectTop?.takeUnless{it.isEmpty}
        val source=when { displayTop!=null->"Display.cutout";windowTop!=null->"WindowInsets.cutout";else->"fallback" }
        val camera=when {
            displayTop!=null->CameraBox(displayTop.left.toFloat(),displayTop.top.toFloat(),displayTop.right.toFloat(),displayTop.bottom.toFloat())
            windowTop!=null->{
                val dx=nx-windowOrigin[0];val dy=ny-windowOrigin[1]
                CameraBox(windowTop.left+dx,windowTop.top+dy,windowTop.right+dx,windowTop.bottom+dy)
            }
            else->null
        }
        val st=safe?.top?.toFloat() ?: 0f
        val sl=safe?.left?.toFloat() ?: 0f
        val sr=safe?.right?.toFloat() ?: 0f
        val changed=cameraOnScreen!=camera||cameraSource!=source||originX!=nx||originY!=ny||safeTop!=st||safeLeft!=sl||safeRight!=sr
        cameraOnScreen=camera;cameraSource=source;originX=nx;originY=ny
        safeTop=st;safeLeft=sl;safeRight=sr
        if(changed)invalidate()
        return changed
    }
    private fun placement(w:Int=width)=CameraAnchorGeometry.place(w,d,originX,originY,cameraOnScreen,safeLeft,safeRight,settings.cameraOffsetX,settings.cameraOffsetY)
    fun compactBounds(w:Int=width):RectF {
        val q=placement(w).body
        compact.set(q.left,q.top,q.right,q.bottom)
        return RectF(compact)
    }
    fun geometryReport():String {
        val q=placement()
        val box=cameraOnScreen
        val camera=if(box==null)"not reported" else "x=${box.centerX.roundToInt()} y=${box.centerY.roundToInt()}"
        return "${cameraSource} | camera ${camera} | view y=${originY.roundToInt()} | prism top=${(q.body.top+originY).roundToInt()}px"+if(q.clipped)" | OEM top constrained" else ""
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
        val placement=placement()
        val c=compactBounds()
        val ax=placement.anchorX
        val ay=placement.anchorY
        val seedW=min(max(9*d,(cameraOnScreen?.width ?: 26*d)/2+3*d),c.width()/2)
        val seedH=8*d
        val pulse=1f+(if(s.reduceMotion)0f else .018f*sin(f.phase*1.9f)) + .035f*f.audio
        val cx=mix(ax,c.centerX(),v); val cy=mix(ay,c.top+c.height()/2*pulse,v)
        val hw=mix(seedW,c.width()/2*pulse,v); val hh=mix(seedH,c.height()/2*pulse,v)
        val dest=if(panel.isEmpty)RectF(12*d,safeTop+4*d,width-12*d,safeTop+154*d) else panel
        val x=mix(cx,dest.centerX(),m); val y=mix(cy,dest.centerY(),m)
        val w=max(1f,mix(hw,dest.width()/2,m)); val h=max(1f,mix(hh,dest.height()/2,m))
        shape.set(x-w,y-h,x+w,y+h)
        val localCamera=cameraOnScreen?.let{CameraBox(it.left-originX,it.top-originY,it.right-originX,it.bottom-originY)}
        val cover=CameraCoverGeometry.calculate(CameraBox(shape.left,shape.top,shape.right,shape.bottom),localCamera,ax,ay,d,width.toFloat(),height.toFloat())
        glassActive=onGlassFrame?.invoke(GlassMotionFrame(shape.left,shape.top,shape.width(),shape.height(),v,m,f.audio,f.phase,s.glass,s.strength,s.spread,
            cover,shape.left+originX,shape.top+originY,screenWidth,screenHeight))==true
        // Do not draw a second opaque gradient beneath transparent Backdrop.
        // The independent black camera mask is above both renderers.
        val prismVisibility=if(glassActive)0f else v
        // The black cap visually surrounds the physical hole; system icons remain OS-owned.
        val join=if(!placement.detected || abs(ax-c.centerX())>c.width()*.37f)0f else (1f-m)*v
        val edge=when(s.style){MotionStyle.ORB->0f;MotionStyle.FUSION->.018f;MotionStyle.EDGE->.055f}*f.edge*v*s.strength
        if(edge>.001f) {
            paint.shader=null;paint.style=Paint.Style.STROKE;paint.strokeWidth=2*d
            paint.color=Color.argb((edge*255).roundToInt(),230,235,244)
            canvas.drawRoundRect(RectF(2*d,2*d,width-2*d,height-2*d),24*d,24*d,paint)
            paint.style=Paint.Style.FILL
        }
        raster.set(min(shape.left,ax-16*d)-25*d,min(shape.top,ay)-20*d,max(shape.right,ax+16*d)+25*d,shape.bottom+32*d)
        raster.intersect(0f,0f,width.toFloat(),height.toFloat())
        if(prismVisibility<=.001f) {
            // Glass host owns the material. No double tint or ghost perimeter.
        } else if(shader!=null && !gpuFailed && canvas.isHardwareAccelerated) {
            try {
                shader.setFloatUniform("uShape",x,y,w,h)
                shader.setFloatUniform("uAnchor",ax,ay,seedW,join)
                shader.setFloatUniform("uDp",d)
                shader.setFloatUniform("uTime",f.phase)
                shader.setFloatUniform("uAudio",f.audio)
                shader.setFloatUniform("uVisibility",prismVisibility)
                shader.setFloatUniform("uMorph",m)
                shader.setFloatUniform("uStrength",s.strength)
                shader.setFloatUniform("uSpread",s.spread)
                shader.setFloatUniform("uGlass",s.glass)
                shader.setFloatUniform("uSafeTop",safeTop)
                paint.color=Color.WHITE;paint.alpha=255;paint.shader=shader
                canvas.drawRect(raster,paint)
                paint.shader=null
            } catch(_:Exception) { gpuFailed=true;paint.shader=null;fallback(canvas,shape,f,m,prismVisibility) }
        } else fallback(canvas,shape,f,m,prismVisibility)
        frameCount++;if(fpsTime==0L)fpsTime=now
        if(now-fpsTime>=1_000_000_000L){
            val fps=frameCount*1e9/(now-fpsTime)
            onDiagnostics?.invoke("${rendererName} | ${fps.roundToInt()} fps | ${(1000/fps).roundToInt()} ms | RMS ${(f.audio*100).roundToInt()}%\n${geometryReport()}")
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
        val top=Color.BLACK
        val middle=if(m>.5f)Color.argb(174,18,18,20) else Color.argb(96,90,90,94)
        val bottom=if(m>.5f)Color.argb(188,28,28,30) else Color.argb(115,246,246,248)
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
