package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.CornerRadius
import kotlin.math.abs
import androidx.compose.ui.graphics.lerp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.min
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/** Only accept an aspect-matched full-display assist snapshot; a task-only or
 * rotated image cannot be aligned reliably. No file or network operations. */
private fun matchesDisplay(image:ImageBitmap?,frame:GlassMotionFrame):Boolean {
    if(image==null||frame.screenWidth<=0||frame.screenHeight<=0)return false
    val imageRatio=image.width.toFloat()/image.height.coerceAtLeast(1)
    val displayRatio=frame.screenWidth.toFloat()/frame.screenHeight
    return abs(imageRatio/displayRatio-1f)<.025f
}

/** Real underlying content when Android supplies an explicitly permitted, single
 * assist snapshot. Otherwise draw ONLY translucent local optical material, so
 * the live launcher shows through; do not claim live cross-window refraction. */
@Composable private fun rememberPrismEnvironment(frame:GlassMotionFrame,snapshot:ImageBitmap?):Backdrop {
    val live=rememberUpdatedState(frame)
    val image=rememberUpdatedState(snapshot)
    return rememberCanvasBackdrop {
        val f=live.value
        val img=image.value
        val captured=matchesDisplay(img,f)
        if(captured&&img!=null){
            drawImage(image=img,srcOffset=IntOffset.Zero,srcSize=IntSize(img.width,img.height),
                dstOffset=IntOffset(-f.screenX.roundToInt(),-f.screenY.roundToInt()),
                dstSize=IntSize(f.screenWidth,f.screenHeight),filterQuality=FilterQuality.Medium)
        }
        val m=f.morph.coerceIn(0f,1f)
        // Crucial: no opaque gray canvas in the glass region. Only the compact
        // upper camera cap is black; the lower lens and full panel transmit light.
        val upper=lerp(Color.Black,Color.Black.copy(alpha=if(captured).53f else .40f),m)
        val middle=lerp(Color(0x404D4D50),Color.Black.copy(alpha=.18f),m)
        val bottom=lerp(Color(0x70F8F8FA),Color(0x301C1C1E),m)
        drawRect(Brush.verticalGradient(0f to upper,.29f to upper,.52f to middle,1f to bottom))
        val gain=(1f-m)*f.strength.coerceIn(0f,1f)
        if(gain>.005f&&size.width>0f&&size.height>0f){
            val w=size.width;val h=size.height
            val amp=(.028f+.085f*f.audio)*h
            val phase=f.phase*2.6f
            // Two broad, tapered caustics with separated warm/cool dispersion.
            // A curved light sheet, not one thin blurred white line.
            val band=(.019f+.020f*f.audio)*h
            val colors=listOf(Color(0xFFFFA86A),Color(0xFFFFE8BB),Color(0xFFFFFFFF),Color(0xFFB9F4FF),Color(0xFF87A8FF))
            for(i in colors.indices){
                val path=Path()
                val shift=(i-2f)*band*.85f
                for(j in 0..40){
                    val u=j/40f;val taper=sin(u*Math.PI).toFloat()
                    val x=w*(.10f+.80f*u)
                    val center=h*.56f+sin(u*6.283185f+phase)*amp*taper
                    val y=center+shift*taper
                    if(j==0)path.moveTo(x,y)else path.lineTo(x,y)
                }
                drawPath(path,colors[i].copy(alpha=(gain*(if(i==2).99f else .78f)).coerceIn(0f,1f)),
                    style=Stroke(width=maxOf(1f,band),cap=androidx.compose.ui.graphics.StrokeCap.Round))
            }
            // Bottom reflection is a transparent localized light, not a white fill.
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha=.20f*gain),Color.Transparent),
                center=Offset(w*.5f,h*.97f),radius=maxOf(1f,w*.43f)))
        }
    }
}

/** Animated actual Backdrop surface: refraction, transmission and moving neutral rim. */
@Composable private fun MotionGlass(frame:GlassMotionFrame,snapshot:ImageBitmap?,reduced:Boolean){
    val density=LocalDensity.current
    val m=frame.morph.coerceIn(0f,1f)
    val v=frame.visibility.coerceIn(0f,1f)
    val amount=frame.glass.coerceIn(0f,1f)
    val captured=matchesDisplay(snapshot,frame)
    val minSide=min(frame.width,frame.height).coerceAtLeast(1f)
    val radiusPx=((1f-m)*minSide*.49f+m*with(density){31.dp.toPx()}).coerceIn(0f,minSide*.5f)
    val shape=RoundedCornerShape(with(density){radiusPx.toDp()})
    val environment=rememberPrismEnvironment(frame,snapshot)
    val material=if(reduced){
        Modifier.clip(shape).background(lerp(OgPalette.Base,OgPalette.Elevated,m))
    }else{
        Modifier.drawBackdrop(
            backdrop=environment,shape={shape},
            effects={
                // Keep the local spectral caustic sharp. For a real captured
                // backdrop use regular-material scattering for readable text.
                vibrancy()
                blur((if(captured)(3f+9f*m) else (.65f+1.5f*m)).dp.toPx())
                val optical=(.5f+.5f*amount)*v
                lens(
                    min(radiusPx*.88f,(10f+17f*m+5f*frame.audio).dp.toPx()*optical),
                    min(minSide*.78f,(19f+21f*m+9f*frame.audio).dp.toPx()*optical),
                    depthEffect=true,chromaticAberration=false
                )
            },
            onDrawSurface={
                // Regular dark material over text; Clear-like transmission for
                // the lower compact lens. No rainbow outline or opaque base.
                val scrim=(if(captured).52f else .57f)*m
                drawRect(Color.Black.copy(alpha=scrim))
                if(size.width>2f&&size.height>2f){
                    val rimAlpha=(.20f+.19f*amount+.10f*frame.audio).coerceIn(0f,.65f)
                    val rim=Brush.verticalGradient(0f to Color.White.copy(alpha=rimAlpha*.45f),
                        .38f to Color.White.copy(alpha=rimAlpha*.12f),
                        .78f to Color.White.copy(alpha=rimAlpha*.78f),1f to Color.White.copy(alpha=rimAlpha))
                    val sw=1.0.dp.toPx()
                    drawRoundRect(brush=rim,topLeft=Offset(sw/2,sw/2),
                        size=androidx.compose.ui.geometry.Size((size.width-sw).coerceAtLeast(1f),(size.height-sw).coerceAtLeast(1f)),
                        cornerRadius=CornerRadius((radiusPx-sw/2).coerceAtLeast(0f)),style=Stroke(sw))
                }
            }
        )
    }
    Box(Modifier.absoluteOffset{IntOffset(frame.left.roundToInt(),frame.top.roundToInt())}
        .requiredSize(with(density){frame.width.coerceAtLeast(1f).toDp()},with(density){frame.height.coerceAtLeast(1f).toDp()})
        .graphicsLayer{alpha=v}.then(material))
}

/** Decorative host. A snapshot is retained only in memory for the current
 * explicitly authorized assistant invocation, and cleared on hide/detach. */
class GlassPanelHost(context:Context):FrameLayout(context) {
    private var frame by mutableStateOf<GlassMotionFrame?>(null)
    private var snapshot by mutableStateOf<ImageBitmap?>(null)
    private var reduced by mutableStateOf(false)
    private var ready=false
    private val compose=ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent {
            SideEffect{ready=true}
            Box(Modifier.fillMaxSize()){
                frame?.let{if(it.visibility>.003f)MotionGlass(it,snapshot,reduced)}
            }
        }
    }
    init {
        isClickable=false;isFocusable=false;clipChildren=false;clipToPadding=false
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(compose,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
    }
    fun configure(settings:MotionSettings){reduced=settings.powerSaving||settings.reduceMotion}
    fun setSnapshot(bitmap:Bitmap?){snapshot=bitmap?.takeUnless{it.isRecycled}?.asImageBitmap()}
    fun sourceDescription():String=if(frame?.let{matchesDisplay(snapshot,it)}==true)"assist snapshot (local)" else "transparent local optics"
    fun present(next:GlassMotionFrame?):Boolean{
        val available=ready&&isAttachedToWindow&&isHardwareAccelerated&&width>0&&height>0&&!reduced
        frame=if(available)next else null
        if(next==null)snapshot=null
        return available&&next!=null
    }
    override fun onDetachedFromWindow(){frame=null;snapshot=null;ready=false;super.onDetachedFromWindow()}
}

/** VoiceInteractionSession has no ComponentActivity lifecycle. Supply real view-tree owners. */
class AssistantCompositionOwner:SavedStateRegistryOwner {
    private val registry=LifecycleRegistry(this)
    private val controller=SavedStateRegistryController.create(this)
    override val lifecycle:Lifecycle get()=registry
    override val savedStateRegistry:SavedStateRegistry get()=controller.savedStateRegistry
    init {
        controller.performAttach()
        controller.performRestore(null)
        registry.currentState=Lifecycle.State.CREATED
    }
    fun install(view:View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }
    fun start(){if(registry.currentState!=Lifecycle.State.DESTROYED)registry.currentState=Lifecycle.State.RESUMED}
    fun stop(){if(registry.currentState!=Lifecycle.State.DESTROYED)registry.currentState=Lifecycle.State.CREATED}
    fun destroy(){registry.currentState=Lifecycle.State.DESTROYED}
}

/** One glass functional layer. The controls on it are thin, unglazed content. */
@Composable fun GlassActionDock(backdrop:Backdrop,onLaunch:()->Unit,onLab:()->Unit,reduced:Boolean,modifier:Modifier=Modifier) {
    val shape=RoundedCornerShape(32.dp)
    val material=if(reduced)Modifier.clip(shape).background(OgPalette.Tertiary)else Modifier.drawBackdrop(
        backdrop=backdrop,shape={shape},
        effects={vibrancy();blur(12.dp.toPx());lens(16.dp.toPx(),24.dp.toPx())},
        onDrawSurface={drawRect(OgPalette.Elevated.copy(alpha=.78f))}
    )
    Row(modifier.then(material).heightIn(min=66.dp).padding(5.dp),
        verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        DockAction("Og を起動",true,onLaunch,reduced,Modifier.weight(1.25f))
        DockAction("Motion Lab",false,onLab,reduced,Modifier.weight(1f))
    }
}

@Composable private fun DockAction(label:String,primary:Boolean,onClick:()->Unit,reduced:Boolean,modifier:Modifier) {
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if(pressed&&!reduced).96f else 1f,if(reduced)snap() else spring(stiffness=500f),label="dockPress")
    Box(modifier.heightIn(min=54.dp).graphicsLayer{scaleX=scale;scaleY=scale}
        .clip(RoundedCornerShape(26.dp))
        .background(if(primary)Color.White else if(pressed)Color.White.copy(alpha=.14f)else Color.Transparent)
        .clickable(interactionSource=source,indication=null,role=Role.Button,onClick=onClick),
        contentAlignment=Alignment.Center) {
        Text(label,fontSize=14.sp,fontWeight=FontWeight.SemiBold,color=if(primary)Color.Black else Color.White)
    }
}

/** Standard content-layer slider; only its thumb becomes a lens during interaction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun OgLiquidSlider(value:Float,onValueChange:(Float)->Unit,valueRange:ClosedFloatingPointRange<Float>,reduced:Boolean=false) {
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val dragged by source.collectIsDraggedAsState()
    val active=(pressed||dragged)&&!reduced
    val backdrop=rememberCanvasBackdrop { drawRect(Brush.horizontalGradient(listOf(OgPalette.Gray,OgPalette.Tertiary))) }
    val scale by animateFloatAsState(if(active)1.13f else 1f,if(reduced)snap() else spring(stiffness=600f),label="sliderThumb")
    val colors=SliderDefaults.colors(thumbColor=Color.White,activeTrackColor=OgPalette.Label,inactiveTrackColor=OgPalette.Tertiary)
    Slider(value=value,onValueChange=onValueChange,valueRange=valueRange,interactionSource=source,
        colors=colors,modifier=Modifier.fillMaxWidth(),
        thumb={
            val thumb=if(active)Modifier.drawBackdrop(backdrop=backdrop,shape={CircleShape},
                effects={blur(3.dp.toPx());lens(7.dp.toPx(),10.dp.toPx())},
                onDrawSurface={drawRect(Color.White.copy(alpha=.62f))})
                else Modifier.clip(CircleShape).background(Color.White)
            Box(Modifier.size(29.dp,21.dp).graphicsLayer{scaleX=scale;scaleY=scale}.then(thumb))
        },
        track={SliderDefaults.Track(sliderState=it,colors=colors)}
    )
}

@Composable fun OgLiquidToggle(checked:Boolean,onCheckedChange:(Boolean)->Unit,reduced:Boolean=false) {
    val source=remember{MutableInteractionSource()}
    val pressed by source.collectIsPressedAsState()
    val active=pressed&&!reduced
    val fraction by animateFloatAsState(if(checked)1f else 0f,if(reduced)snap() else spring(stiffness=500f),label="togglePosition")
    val backdrop=rememberCanvasBackdrop{drawRect(if(checked)OgPalette.Success else OgPalette.Gray)}
    Box(Modifier.size(56.dp,48.dp).toggleable(value=checked,interactionSource=source,indication=null,role=Role.Switch,onValueChange=onCheckedChange),contentAlignment=Alignment.CenterStart) {
        Box(Modifier.size(52.dp,30.dp).clip(CircleShape).background(if(checked)OgPalette.Success else OgPalette.Tertiary))
        val thumb=if(active)Modifier.drawBackdrop(backdrop=backdrop,shape={CircleShape},effects={blur(2.dp.toPx());lens(5.dp.toPx(),9.dp.toPx())},onDrawSurface={drawRect(Color.White.copy(alpha=.76f))})
            else Modifier.clip(CircleShape).background(Color.White)
        Box(Modifier.offset(x=(2+22*fraction).dp).size(26.dp).then(thumb))
    }
}
