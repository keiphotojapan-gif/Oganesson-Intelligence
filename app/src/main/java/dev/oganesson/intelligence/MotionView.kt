package dev.oganesson.intelligence

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import kotlin.math.*

class MotionView(context: Context) : View(context) {
    private val engine = OganessonMotionEngine()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(0xff64d9ff.toInt(),0xff5078ff.toInt(),0xffa476ff.toInt(),0xffff85aa.toInt(),0xffffb47b.toInt(),0xff64d9ff.toInt())
    private val shader = runCatching { RuntimeShader(SHADER) }.getOrNull()
    private var last = 0L
    private var frame = MotionFrame(0f,0f,0f,0f,0f,0f)
    private var running = false
    private var fpsTime = 0L
    private var frameCount = 0
    private var safeTop = 0f
    private var safeBottom = 0f
    private var safeLeft = 0f
    private var safeRight = 0f
    private var radii = FloatArray(4)
    private var anchorX = 0f
    private var anchorY = 0f
    private val panelRect = RectF()
    private val density = resources.displayMetrics.density
    var onDiagnostics: ((String) -> Unit)? = null
    var settings: MotionSettings
        get() = engine.settings
        set(value) { engine.settings = value; invalidate() }
    val rendererName: String get() = if(shader == null) "Canvas fallback" else "AGSL / GPU (hardware canvas only)"
    fun state(next: OgState) { engine.transition(next); running = true; last = 0; invalidate() }
    fun amplitude(value: Float) { engine.setAudio(value) }
    fun panelBounds(rect: RectF) { panelRect.set(rect); invalidate() }
    fun halt() { running = false; engine.reset(); frame = MotionFrame(0f,0f,0f,0f,0f,0f); last = 0L; invalidate() }
    fun geometry(insets: WindowInsets) {
        val s = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        safeTop = s.top.toFloat(); safeBottom = s.bottom.toFloat(); safeLeft = s.left.toFloat(); safeRight = s.right.toFloat()
        radii = intArrayOf(RoundedCorner.POSITION_TOP_LEFT,RoundedCorner.POSITION_TOP_RIGHT,RoundedCorner.POSITION_BOTTOM_RIGHT,RoundedCorner.POSITION_BOTTOM_LEFT).map { insets.getRoundedCorner(it)?.radius?.toFloat() ?: 0f }.toFloatArray()
        val hole = insets.displayCutout?.boundingRectTop
        anchorX = if (hole != null && !hole.isEmpty) hole.exactCenterX() else width / 2f
        anchorY = max(safeTop, hole?.bottom?.toFloat() ?: 0f)
        invalidate()
    }
    override fun onDetachedFromWindow() { halt(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!running || width <= 0 || height <= 0) return
        val now = SystemClock.elapsedRealtimeNanos()
        val dt = if(last == 0L) 1f/60 else ((now-last)/1_000_000_000.0).toFloat().coerceIn(.001f,.12f)
        last = now
        frame = engine.step(dt)
        val f = frame
        val s = settings
        val launch = f.visibility
        val m = f.morph
        val available = max(1f,width-safeLeft-safeRight)
        val center = safeLeft+available/2
        val orbX = lerp(if(anchorX > 0) anchorX else center,center,launch)
        val orbY = lerp(max(safeTop,anchorY) + 8*density, safeTop+65*density,launch)
        val orbW = min(82*density,available*.27f) * (1 + f.audio*.18f)
        val orbH = 25*density*(1+f.audio*.35f)
        val target = if(panelRect.isEmpty) RectF(safeLeft+16*density,safeTop+22*density,width-safeRight-16*density,safeTop+172*density) else panelRect
        val x = lerp(orbX,target.centerX(),m)
        val y = lerp(orbY,target.centerY(),m)
        val halfW = max(1f,lerp(orbW*max(.06f,launch),target.width()/2,m))
        val halfH = max(1f,lerp(orbH*max(.06f,launch),target.height()/2,m))
        val strength = s.strength * f.visibility
        if(shader != null && canvas.isHardwareAccelerated) {
            try {
                shader.setFloatUniform("uSize",width.toFloat(),height.toFloat())
                shader.setFloatUniform("uShape",x,y,halfW,halfH)
                shader.setFloatUniform("uCorners",radii[0],radii[1],radii[2],radii[3])
                shader.setFloatUniform("uAnchor",if(anchorX>0)anchorX else center,max(anchorY,safeTop))
                shader.setFloatUniform("uDp",density)
                shader.setFloatUniform("uTime",f.phase)
                shader.setFloatUniform("uAudio",f.audio)
                shader.setFloatUniform("uVisibility",strength)
                shader.setFloatUniform("uMorph",m)
                shader.setFloatUniform("uLaunch",launch)
                shader.setFloatUniform("uEdge",f.edge)
                shader.setFloatUniform("uOrb",f.orb)
                shader.setFloatUniform("uSpread",s.spread)
                shader.setFloatUniform("uGlass",s.glass)
                paint.shader = shader
                canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint)
                paint.shader = null
            } catch (_: Exception) { paint.shader = null; fallback(canvas,x,y,halfW,halfH,strength,f) }
        } else fallback(canvas,x,y,halfW,halfH,strength,f)
        frameCount++
        if(fpsTime == 0L) fpsTime = now
        if(now-fpsTime >= 1_000_000_000L) {
            val fps = frameCount*1_000_000_000.0/(now-fpsTime)
            onDiagnostics?.invoke("${rendererName} | ${fps.roundToInt()} fps | ${ (1000/fps).roundToInt() } ms | RMS ${(f.audio*100).roundToInt()}%")
            fpsTime = now; frameCount = 0
        }
        if((engine.state == OgState.DISMISSING || engine.state == OgState.CANCELLED || engine.state == OgState.IDLE) && f.visibility < .008f) { halt(); return }
        if(isShown && isAttachedToWindow && running) {
            if(s.reduceMotion || s.powerSaving) postInvalidateDelayed(33L) else postInvalidateOnAnimation()
        }
    }
    private fun fallback(canvas: Canvas,x:Float,y:Float,w:Float,h:Float,alpha:Float,f:MotionFrame) {
        val spectrum = SweepGradient(width/2f,height/2f,colors,null)
        val matrix = Matrix(); matrix.setRotate(f.phase*42f,width/2f,height/2f); spectrum.setLocalMatrix(matrix)
        paint.shader = spectrum; paint.style = Paint.Style.STROKE
        val edgeRect = RectF(density*2,density*2,width-density*2,height-density*2)
        val path = Path(); path.addRoundRect(edgeRect,floatArrayOf(radii[0],radii[0],radii[1],radii[1],radii[2],radii[2],radii[3],radii[3]),Path.Direction.CW)
        for(i in 8 downTo 1) { paint.strokeWidth = density*(i*3f+f.audio*5); paint.alpha = (alpha*f.edge*if(i==1)230 else 11).toInt().coerceIn(0,255); canvas.drawPath(path,paint) }
        paint.style = Paint.Style.FILL; paint.shader = null
        if(f.orb > .01f) {
            val bounds = RectF(x-w,y-h,x+w,y+h); val r = min(h,lerp(h,24*density,f.morph))
            paint.color = Color.argb((alpha*f.orb*200).toInt(),17,17,25); canvas.drawRoundRect(bounds,r,r,paint)
            paint.shader = spectrum; paint.style=Paint.Style.STROKE; paint.strokeWidth = 2*density; paint.alpha=(alpha*f.orb*240).toInt(); canvas.drawRoundRect(bounds,r,r,paint)
            paint.style=Paint.Style.FILL; paint.shader=null
            if(f.morph < .5f) for(i in -9..9) {
                val wave = (3+f.audio*16)*density*(.45f+.55f*abs(sin(i*.65f+f.phase*6)))
                paint.color = Color.argb((alpha*f.orb*230).toInt(),200,210,255)
                canvas.drawRoundRect(x+i*w/13-density,y-wave,x+i*w/13+density,y+wave,density,density,paint)
            }
        }
        paint.alpha=255
    }
    private fun lerp(a:Float,b:Float,t:Float) = a+(b-a)*t
    companion object {
        // Premultiplied output. This shader draws its own optical material; it never samples other apps.
        private const val SHADER = """
            uniform float2 uSize;
            uniform float4 uShape;
            uniform float4 uCorners;
            uniform float2 uAnchor;
            uniform float uDp;
            uniform float uTime;
            uniform float uAudio;
            uniform float uVisibility;
            uniform float uMorph;
            uniform float uLaunch;
            uniform float uEdge;
            uniform float uOrb;
            uniform float uSpread;
            uniform float uGlass;
            float roundBox(float2 p, float2 b, float r) {
                float2 q=abs(p)-b+float2(r);
                return length(max(q,float2(0.0)))+min(max(q.x,q.y),0.0)-r;
            }
            float smin(float a,float b,float k) { float h=clamp(0.5+0.5*(b-a)/k,0.0,1.0); return mix(b,a,h)-k*h*(1.0-h); }
            float3 spectrum(float t) {
                return clamp(float3(.64,.55,.77)+float3(.36,.39,.22)*cos(6.28318*(float3(t)+float3(.02,.32,.63))),0.0,1.0);
            }
            half4 main(float2 p) {
                float2 mid=uSize*.5;
                float2 q=p-mid;
                float corner=q.y<0.0 ? (q.x<0.0?uCorners.x:uCorners.y) : (q.x<0.0?uCorners.w:uCorners.z);
                float d=abs(roundBox(q,mid-float2(2.0*uDp),max(corner,1.0)));
                float a=atan(q.y,q.x)/6.28318;
                float flow=a-uTime*.11+.075*sin(a*23.0+uTime*2.1);
                float width=uDp*(7.0+18.0*uSpread+8.0*uAudio);
                float pulse=.60+.40*sin(a*18.85-uTime*2.7)*sin(a*18.85-uTime*2.7);
                float core=exp(-d/(1.6*uDp));
                float inner=exp(-d/(width*.45));
                float halo=exp(-d/width)*.28;
                float ea=clamp((core*.82+inner*.52+halo)*pulse*uVisibility*uEdge,0.0,.96);
                float3 ec=spectrum(flow);
                float2 local=p-uShape.xy;
                float radius=min(uShape.w,mix(uShape.w,24.0*uDp,uMorph));
                float sd=roundBox(local,uShape.zw,max(1.0,radius));
                float link=(1.0-smoothstep(.32,.83,uLaunch))*(1.0-uMorph);
                float drop=length(p-uAnchor)-max(1.0,9.0*uDp*link);
                sd=mix(sd,smin(sd,drop,max(1.0,25.0*uDp*link)),link);
                float inside=1.0-smoothstep(-1.2*uDp,1.2*uDp,sd);
                float rim=exp(-abs(sd)/(2.4*uDp));
                float fog=exp(-max(sd,0.0)/(13.0*uDp))*.22;
                float angle=atan(local.y,local.x)/6.28318;
                float3 oc=spectrum(angle+uTime*.09+.17*sin(local.x/max(uShape.z,1.0)*3.0));
                float highlight=pow(clamp(1.0-(local.y/uShape.w+1.0)*.5,0.0,1.0),3.0);
                float glass=inside*(.45+.25*uGlass);
                float oa=clamp((glass+rim*.48+fog*.25)*uVisibility*uOrb,0.0,.96);
                float3 material=mix(float3(.06,.065,.10),oc,.18*uGlass+rim*.65+highlight*.12);
                float lx=local.x/max(uShape.z,1.0);
                float envelope=max(0.0,1.0-lx*lx);
                float wave=(sin(lx*12.0+uTime*6.0)+.42*sin(lx*24.0-uTime*4.0))*(2.3+12.0*uAudio)*uDp*envelope;
                float wave2=(sin(lx*13.0-uTime*4.0)+.5*cos(lx*20.0+uTime*3.0))*(1.7+8.0*uAudio)*uDp*envelope;
                float wv=(exp(-abs(local.y-wave)/(1.25*uDp))+.65*exp(-abs(local.y-wave2)/(2.0*uDp)))*envelope*inside*(1.0-uMorph);
                material=mix(material,mix(oc,float3(1.0),.55),clamp(wv,0.0,1.0));
                float outA=oa+ea*(1.0-oa);
                float3 outC=material*oa+ec*ea*(1.0-oa);
                return half4(half3(outC),half(outA));
            }
        """
    }
}
