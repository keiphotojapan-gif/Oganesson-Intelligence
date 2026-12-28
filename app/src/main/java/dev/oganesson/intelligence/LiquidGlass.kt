package dev.oganesson.intelligence

import android.content.Context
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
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

/** A live optical environment, sampled by Kyant Backdrop throughout the motion.
 * This texture is generated locally, not captured from other apps. The colored
 * caustic is inside the prism; the outer glass is deliberately monochrome. */
@Composable private fun rememberPrismEnvironment(frame:GlassMotionFrame):Backdrop {
    val live=rememberUpdatedState(frame)
    return rememberCanvasBackdrop {
        val f=live.value
        val m=f.morph.coerceIn(0f,1f)
        val upper=OgPalette.Base
        val silver=lerp(Color(0xFFD6D6D9),OgPalette.Elevated,m)
        val mid=lerp(Color(0xFF5B5B60),OgPalette.Base,m)
        drawRect(Brush.verticalGradient(0f to upper,.36f to upper,.58f to mid,1f to silver))
        val gain=(1f-m)*f.strength.coerceIn(0f,1f)
        if(gain>.005f&&size.width>0f&&size.height>0f){
            val w=size.width;val h=size.height
            val amplitude=(.018f+.075f*f.audio)*h
            val phase=f.phase*2.4f
            val band=(.014f+.013f*f.audio)*h
            val colors=listOf(Color(0xFFFFB976),Color(0xFFF9F7EC),Color(0xFFEFFFFF),Color(0xFF9DD9FF))
            // A continuously moving internal light sheet, refracted by drawBackdrop below.
            for(i in colors.indices){
                val path=Path()
                val shift=(i-1.5f)*band*.64f
                for(j in 0..32){
                    val u=j/32f
                    val taper=sin(u*Math.PI).toFloat()
                    val x=w*(.09f+.82f*u)
                    val y=h*.53f+sin(u*6.283185f+phase)*amplitude*taper+shift*taper
                    if(j==0)path.moveTo(x,y)else path.lineTo(x,y)
                }
                drawPath(path,colors[i].copy(alpha=(gain*(if(i==1||i==2).92f else .42f)).coerceIn(0f,1f)),
                    style=androidx.compose.ui.graphics.drawscope.Stroke(width=maxOf(1f,band),cap=androidx.compose.ui.graphics.StrokeCap.Round))
            }
        }
    }
}

/** The glass itself moves, grows, contracts and changes optical thickness.
 * No end-of-transition substitution or static rectangular target surface. */
@Composable private fun MotionGlass(frame:GlassMotionFrame,reduced:Boolean){
    val density=LocalDensity.current
    val m=frame.morph.coerceIn(0f,1f)
    val v=frame.visibility.coerceIn(0f,1f)
    val amount=frame.glass.coerceIn(0f,1f)
    val minSide=min(frame.width,frame.height).coerceAtLeast(1f)
    val radiusPx=((1f-m)*minSide*.49f+m*with(density){31.dp.toPx()}).coerceIn(0f,minSide*.5f)
    val radius=with(density){radiusPx.toDp()}
    val shape=RoundedCornerShape(radius)
    val environment=rememberPrismEnvironment(frame)
    val material=if(reduced){
        Modifier.clip(shape).background(lerp(OgPalette.Base,OgPalette.Elevated,m))
    }else{
        Modifier.drawBackdrop(
            backdrop=environment,
            shape={shape},
            effects={
                // Apple: larger morphs get richer lensing and scattering. Kyant:
                // blur before lens; height <= corner radius; amount <= min dimension.
                blur(((1.6f+8f*m)*(.55f+.45f*amount)).dp.toPx())
                lens(
                    min(radiusPx*.80f,(5f+15f*m+4f*frame.audio).dp.toPx()*amount*v),
                    min(minSide*.72f,(9f+21f*m+8f*frame.audio).dp.toPx()*amount*v),
                    depthEffect=true,chromaticAberration=false
                )
            },
            onDrawSurface={
                drawRect(OgPalette.Base.copy(alpha=(.035f+.30f*m).coerceIn(0f,1f)))
            }
        )
    }
    Box(
        Modifier.absoluteOffset{IntOffset(frame.left.roundToInt(),frame.top.roundToInt())}
            .requiredSize(with(density){frame.width.coerceAtLeast(1f).toDp()},with(density){frame.height.coerceAtLeast(1f).toDp()})
            .graphicsLayer{alpha=v}
            .then(material)
    )
}

/** Full-sized host, but only the animated prism's bounded region has a render effect.
 * The original AGSL/Canvas remains available if Compose has not attached. */
class GlassPanelHost(context:Context):FrameLayout(context) {
    private var frame by mutableStateOf<GlassMotionFrame?>(null)
    private var reduced by mutableStateOf(false)
    private var ready=false
    private val compose=ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent {
            SideEffect{ready=true}
            Box(Modifier.fillMaxSize()){
                frame?.let{if(it.visibility>.003f)MotionGlass(it,reduced)}
            }
        }
    }
    init {
        isClickable=false;isFocusable=false;clipChildren=false;clipToPadding=false
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(compose,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
    }
    fun configure(settings:MotionSettings){reduced=settings.powerSaving||settings.reduceMotion}
    fun present(next:GlassMotionFrame?):Boolean{
        val available=ready&&isAttachedToWindow&&isHardwareAccelerated&&width>0&&height>0&&!reduced
        frame=if(available)next else null
        return available&&next!=null
    }
    override fun onDetachedFromWindow(){frame=null;ready=false;super.onDetachedFromWindow()}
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
