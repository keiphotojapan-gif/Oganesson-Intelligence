package dev.oganesson.intelligence

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.Log
import kotlin.math.min

/** Original AGSL implementation. Sample real pixels if Android supplies an authorized
 * screenshot, or a local optical field otherwise. No screen capture is done here. */
class RefractiveOptics(private val snapshot:Bitmap?,private val testPattern:Boolean) {
    private val program=runCatching{RuntimeShader(SOURCE)}.onFailure{Log.w("OgOptics","AGSL compilation failed; using Backdrop source fallback",it)}.getOrNull()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var failed=false
    init {
        val input=if(snapshot!=null&&!snapshot.isRecycled)
            BitmapShader(snapshot,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        else LinearGradient(0f,0f,1f,1f,Color.BLACK,Color.BLACK,Shader.TileMode.CLAMP)
        runCatching{program?.setInputShader("uBackdrop",input)}.onFailure{failed=true;Log.w("OgOptics","Unable to bind optical input shader",it)}
    }
    fun draw(canvas:Canvas,width:Float,height:Float,frame:GlassMotionFrame,density:Float,validImage:Boolean):Boolean {
        val shader=program?:return false
        if(failed||!canvas.isHardwareAccelerated||width<1f||height<1f)return false
        return try {
            val source=if(validImage&&snapshot!=null)1f else if(testPattern)2f else 0f
            shader.setFloatUniform("uSize",width,height)
            shader.setFloatUniform("uOrigin",frame.screenX,frame.screenY)
            shader.setFloatUniform("uDisplay",frame.screenWidth.coerceAtLeast(1).toFloat(),frame.screenHeight.coerceAtLeast(1).toFloat())
            shader.setFloatUniform("uImage",snapshot?.width?.toFloat()?:1f,snapshot?.height?.toFloat()?:1f)
            shader.setFloatUniform("uMode",source)
            shader.setFloatUniform("uDp",density.coerceAtLeast(.1f))
            shader.setFloatUniform("uMorph",frame.morph.coerceIn(0f,1f))
            shader.setFloatUniform("uTime",frame.phase)
            shader.setFloatUniform("uAudio",frame.audio.coerceIn(0f,1f))
            shader.setFloatUniform("uStrength",frame.strength.coerceIn(0f,1f))
            shader.setFloatUniform("uGlass",frame.glass.coerceIn(0f,1f))
            paint.shader=shader
            canvas.drawRect(0f,0f,width,height,paint)
            paint.shader=null
            true
        }catch(error:Exception){paint.shader=null;failed=true;Log.w("OgOptics","Optical drawing failed; using Backdrop source fallback",error);false}
    }
    companion object {
        // Inspired by geometric optics, not a copy of proprietary shaders.
        // SDF bevel -> normal -> coordinate displacement -> RGB sampling -> scattering.
        const val SOURCE="""
uniform shader uBackdrop;
uniform float2 uSize;
uniform float2 uOrigin;
uniform float2 uDisplay;
uniform float2 uImage;
uniform float uMode;
uniform float uDp;
uniform float uMorph;
uniform float uTime;
uniform float uAudio;
uniform float uStrength;
uniform float uGlass;
float sdf(float2 p,float2 b,float r){
    float2 q=abs(p)-b+float2(r);
    return length(max(q,float2(0.0)))+min(max(q.x,q.y),0.0)-r;
}
float g(float x,float s){return exp(-.5*x*x/max(.00001,s*s));}
float3 internalField(float2 p){
    float2 uv=p/max(uSize,float2(1.0));
    float x=(uv.x-.5)*2.0;
    float y=uv.y;
    float taper=pow(max(0.0,1.0-x*x),1.6);
    float center=.55+(.035+.11*uAudio)*sin(x*3.6-uTime*2.1)*taper;
    float separation=(.055+.075*uAudio)*taper;
    float t1=center-separation;
    float t2=center+separation;
    float band=.019+.017*uAudio;
    float split=.024+.012*uAudio;
    float3 l1=float3(g(y-t1+split,band),g(y-t1,band),g(y-t1-split,band));
    float3 l2=float3(g(y-t2+split*.75,band),g(y-t2,band),g(y-t2-split*.75,band));
    float focus=taper*g(y-center,.105);
    float silver=smoothstep(.38,1.0,y)*(.42+.38*g(x,.82));
    float3 base=float3(silver*.80,silver*.83,silver*.88);
    float3 light=(l1*.74+l2*.59)*taper+float3(.18,.20,.24)*focus;
    return clamp(base+light*uStrength,0.0,1.0);
}
half4 sampleSource(float2 p){
    if(uMode>1.5){
        // Synthetic test chart, only in Motion Lab. Not a wallpaper capture.
        float2 q=(uOrigin+p)/(24.0*uDp);
        float2 cell=floor(q);
        float check=mod(cell.x+cell.y,2.0);
        float line=max(step(.94,fract(q.x)),step(.94,fract(q.y)));
        float3 c=mix(float3(.08,.12,.18),float3(.43,.54,.65),check);
        return half4(half3(mix(c,float3(.92),line*.9)),1.0);
    }
    if(uMode>.5){
        float2 q=(uOrigin+p)*uImage/max(uDisplay,float2(1.0));
        q=clamp(q,float2(.5),max(float2(.5),uImage-float2(.5)));
        return uBackdrop.eval(q);
    }
    return half4(half3(internalField(p)),1.0);
}
half4 main(float2 p){
    float2 h=max(uSize*.5,float2(1.0));
    float2 local=p-h;
    float r=min(min(h.x,h.y),mix(min(h.x,h.y)*.95,31.0*uDp,uMorph));
    float sd=sdf(local,h,r);
    float e=max(1.0,uDp*.6);
    float2 n=float2(sdf(local+float2(e,0.0),h,r)-sdf(local-float2(e,0.0),h,r),
                    sdf(local+float2(0.0,e),h,r)-sdf(local-float2(0.0,e),h,r));
    n=n/max(length(n),.001);
    float depth=max(1.0,min(r*.88,(15.0+9.0*uAudio)*uDp));
    float t=clamp(1.0+sd/depth,0.0,1.0);
    float bend=1.0-sqrt(max(0.0,1.0-t*t));
    float amount=min(min(h.x,h.y)*.52,(13.0+9.0*uMorph+7.0*uAudio)*uDp)*(.55+.45*uGlass);
    float2 refracted=p-local*(.045+.035*uGlass)-n*amount*bend;
    float dispersion=(1.0-uMorph*.8)*(1.0+1.3*uAudio)*uDp*t;
    float2 delta=n*dispersion;
    float3 c=float3(sampleSource(refracted+delta).r,sampleSource(refracted).g,sampleSource(refracted-delta).b);
    if(uMode>.5){
        float b=(1.2+3.4*uMorph)*uDp;
        float3 blurColor=(float3(sampleSource(refracted+float2(b,0.0)).rgb)+
            float3(sampleSource(refracted-float2(b,0.0)).rgb)+
            float3(sampleSource(refracted+float2(0.0,b)).rgb)+
            float3(sampleSource(refracted-float2(0.0,b)).rgb))*.25;
        c=mix(c,blurColor,.20+.43*uMorph);
    }
    float2 uv=p/max(uSize,float2(1.0));
    float cap=(1.0-smoothstep(.25,.44,uv.y))*(1.0-uMorph);
    float3 caustic=internalField(refracted);
    if(uMode>.5)c=mix(c,caustic,(1.0-uMorph)*.48);
    c=mix(c,float3(0.0),cap);
    // Dark regular material; maintain text contrast but retain distorted details.
    if(uMode>.5)c*=1.0-.55*uMorph;
    else c=mix(c,float3(.055,.055,.060),uMorph*.93);
    float bevel=exp(-abs(sd)/(2.4*uDp));
    float spec=pow(clamp(abs(dot(n,float2(-.48,-.877))),0.0,1.0),5.0);
    float fresnel=(.035+.39*spec)*bevel;
    c=mix(c,float3(.95,.97,1.0),fresnel);
    float a=1.0;
    if(uMode<.5)a=mix(mix(.58,.995,cap),.81,uMorph);
    return half4(half3(clamp(c,0.0,1.0)*a),half(a));
}
"""
    }
}
