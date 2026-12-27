package dev.oganesson.intelligence

/** Analytic optical approximation: internal dispersed caustic, neutral Fresnel rim,
 * opaque upper cap and silver transmitted lower hemisphere. Premultiplied RGBA. */
object PrismShader {
    const val SOURCE = """
uniform float4 uShape;
uniform float4 uAnchor;
uniform float uDp;
uniform float uTime;
uniform float uAudio;
uniform float uVisibility;
uniform float uMorph;
uniform float uStrength;
uniform float uSpread;
uniform float uGlass;
uniform float uSafeTop;
float roundedBox(float2 p,float2 b,float r) {
    float2 q=abs(p)-b+float2(r);
    return length(max(q,float2(0.0)))+min(max(q.x,q.y),0.0)-r;
}
float smoothUnion(float a,float b,float k) {
    float h=clamp(.5+.5*(b-a)/k,0.0,1.0);
    return mix(b,a,h)-k*h*(1.0-h);
}
float gauss(float x,float sigma) { return exp(-.5*x*x/(sigma*sigma)); }
half4 main(float2 p) {
    float2 local=p-uShape.xy;
    float2 halfSize=max(uShape.zw,float2(1.0));
    float2 uv=local/halfSize;
    float2 a=abs(uv);
    float superLength=pow(pow(a.x,2.65)+pow(a.y,2.65),1.0/2.65);
    float orbD=(superLength-1.0)*min(halfSize.x,halfSize.y);
    float radius=min(min(halfSize.x,halfSize.y),31.0*uDp);
    float panelD=roundedBox(local,halfSize,radius);
    float sd=mix(orbD,panelD,uMorph);
    // Black neck connects the upper cap to the reported camera edge. Do not draw on the sensor.
    float neckW=max(1.0,uAnchor.z*.70);
    float neckH=max(1.0,4.0*uDp);
    float neckD=roundedBox(p-float2(uAnchor.x,uAnchor.y+neckH),float2(neckW,neckH),neckH);
    sd=mix(sd,smoothUnion(sd,neckD,9.0*uDp),uAnchor.w);
    float mask=1.0-smoothstep(-.8*uDp,.8*uDp,sd);
    float inside=clamp(1.0-superLength*superLength,0.0,1.0);
    float normalZ=sqrt(inside);
    float fresnel=.035+.965*pow(1.0-normalZ,5.0);
    float upper=1.0-smoothstep(-.32,.32,uv.y);
    float silver=smoothstep(-.22,.99,uv.y);
    float lowerFocus=gauss(uv.x,.85)*pow(clamp((uv.y+1.0)*.5,0.0,1.0),2.4);
    float3 dark=float3(.009,.009,.012);
    float3 silverColor=float3(.88,.89,.91);
    float3 glass=mix(dark,silverColor,silver*.78+lowerFocus*.19);
    glass=mix(glass,dark,upper*.55);
    // The caustic is a pair of tapered curved light sheets, not an RGB border.
    float envelope=pow(clamp(1.0-uv.x*uv.x,0.0,1.0),1.7);
    float motion=(.035+.13*uAudio)*sin(uv.x*3.8-uTime*2.1);
    float lens=(.075+.22*uAudio)*envelope;
    float y0=.05+motion+(.015*sin(uTime*.8));
    float width=.022+.024*uAudio;
    float topWave=y0-lens*(.7+.3*sin(uTime*1.1));
    float bottomWave=y0+lens;
    float g1=gauss(uv.y-topWave,width);
    float g2=gauss(uv.y-bottomWave,width*1.15);
    float dispersion=.030+.018*uAudio;
    float3 spectral=float3(
        gauss(uv.y-topWave+dispersion,width*1.25)+.47*gauss(uv.y-bottomWave+dispersion,width*1.45),
        gauss(uv.y-topWave,width*1.25)+.69*gauss(uv.y-bottomWave,width*1.45),
        .62*gauss(uv.y-topWave-dispersion,width*1.25)+gauss(uv.y-bottomWave-dispersion,width*1.45)
    );
    float light=clamp((g1+g2)*.66*envelope,0.0,1.0);
    float glow=gauss(uv.y-y0,.12+.075*uAudio)*envelope;
    glass=clamp(glass+spectral*envelope*uStrength*.53+float3(.36,.40,.46)*glow*uStrength*.22,0.0,1.0);
    glass=mix(glass,float3(.99,.99,1.0),light*uStrength*.42);
    float rim=exp(-abs(sd)/(1.1*uDp));
    float neutralRim=rim*(.07+.54*smoothstep(-.12,.75,uv.y))*(.70+.30*fresnel);
    glass=mix(glass,float3(.97,.98,1.0),neutralRim);
    float orbAlpha=mix(.78,.985,upper)+.09*lowerFocus;
    orbAlpha=clamp(orbAlpha+neutralRim*.12,.0,.995);
    // Panel prioritizes legibility. Keep the rainbow at its lower internal highlight only.
    float panelGradient=smoothstep(-.7,1.0,uv.y);
    float3 panelColor=mix(float3(.015,.016,.019),float3(.14,.15,.17),panelGradient);
    float panelCaustic=gauss(uv.y-.80,.055)*envelope*.13*uStrength;
    panelColor+=float3(.68,.78,.89)*panelCaustic;
    panelColor=mix(panelColor,float3(.83,.85,.89),rim*(.10+.17*panelGradient));
    float panelAlpha=mix(.98,.82,panelGradient*uGlass);
    float alpha=mask*mix(orbAlpha,panelAlpha,uMorph)*uVisibility;
    float3 rgb=mix(glass,panelColor,uMorph);
    // Subtle neutral shadow is localized, not a full-screen emission.
    float shadow=exp(-max(sd,0.0)/(uDp*(5.0+6.0*uSpread)))*.16*(1.0-mask)*uVisibility;
    shadow*=smoothstep(uSafeTop-uDp*2.0,uSafeTop+uDp*6.0,p.y);
    float outA=alpha+shadow*(1.0-alpha);
    return half4(half3(rgb*alpha),half(outA));
}
"""
}
