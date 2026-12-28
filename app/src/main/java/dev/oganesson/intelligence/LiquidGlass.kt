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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
private fun matchesDisplay(image:Bitmap?,frame:GlassMotionFrame):Boolean {
    if(image==null||image.isRecycled)return false
    return AssistBackdropPolicy.matchesDisplay(image.width,image.height,frame.screenWidth,frame.screenHeight)
}

/** Backdrop source contains actual spatial optical detail rather than a transparent fill.
 * For real screenshots use the original display coordinate system. The AGSL field already
 * samples displaced RGB channels; Backdrop adds a second, bounded edge lens and scattering. */
@Composable private fun rememberPrismEnvironment(frame:GlassMotionFrame,snapshot:Bitmap?):Backdrop {
    val live=rememberUpdatedState(frame)
    val optics=remember(snapshot){RefractiveOptics(snapshot)}
    val image=remember(snapshot){snapshot?.takeUnless{it.isRecycled}?.asImageBitmap()}
    val density=LocalDensity.current.density
    return rememberCanvasBackdrop {
        val f=live.value
        val captured=matchesDisplay(snapshot,f)
        var drawn=false
        drawIntoCanvas { c->drawn=optics.draw(c.nativeCanvas,size.width,size.height,f,density,captured) }
        if(!drawn){
            // Kyant still receives real pixels when the optional native shader is unavailable.
            if(captured&&image!=null){
                drawImage(image=image,srcOffset=IntOffset.Zero,srcSize=IntSize(image.width,image.height),
                    dstOffset=IntOffset(-f.screenX.roundToInt(),-f.screenY.roundToInt()),
                    dstSize=IntSize(f.screenWidth,f.screenHeight),filterQuality=FilterQuality.Medium)
            }else{
                val m=f.morph.coerceIn(0f,1f)
                drawRect(Brush.verticalGradient(0f to Color.Black,.29f to Color.Black,
                    .54f to Color(0x9949494D),1f to lerp(Color(0xAABFC0C6),Color(0xE81C1C1E),m)))
                val w=size.width;val h=size.height
                val alpha=(1f-m)*f.strength
                for(i in 0..1){
                    val path=Path()
                    for(j in 0..40){
                        val u=j/40f
                        val taper=sin(u*Math.PI).toFloat()
                        val y=h*(.55f+sin(u*6.28f-f.phase*2f)*.05f*taper+(i-.5f)*.12f*taper)
                        if(j==0)path.moveTo(w*(.10f+.8f*u),y)else path.lineTo(w*(.10f+.8f*u),y)
                    }
                    drawPath(path,if(i==0)Color(0xFFFFD5A0).copy(alpha=alpha)else Color(0xFFA6E8FF).copy(alpha=alpha),
                        style=Stroke(width=maxOf(1f,h*.027f)))
                }
            }
        }
    }
}

@Composable private fun MotionGlass(frame:GlassMotionFrame,snapshot:Bitmap?){
    val density=LocalDensity.current
    val m=frame.morph.coerceIn(0f,1f)
    val v=frame.visibility.coerceIn(0f,1f)
    val amount=frame.glass.coerceIn(0f,1f)
    val captured=matchesDisplay(snapshot,frame)
    val minSide=min(frame.width,frame.height).coerceAtLeast(1f)
    val radiusPx=((1f-m)*minSide*.49f+m*with(density){31.dp.toPx()}).coerceIn(0f,minSide*.5f)
    val shape=RoundedCornerShape(with(density){radiusPx.toDp()})
    val environment=rememberPrismEnvironment(frame,snapshot)
    val material=Modifier.drawBackdrop(
        backdrop=environment,shape={shape},
        effects={
            vibrancy()
            // Small blur preserves visibly warped edges instead of smearing them away.
            blur((if(captured)(1.5f+3.5f*m) else (.40f+.8f*m)).dp.toPx())
            val optical=(.65f+.35f*amount)*v
            lens(min(radiusPx*.86f,(12f+7f*m).dp.toPx()*optical),
                min(minSide*.63f,(16f+11f*m+5f*frame.audio).dp.toPx()*optical),
                depthEffect=true,chromaticAberration=false)
        },
        onDrawSurface={
            // The camera cap is integral to the compact glass. The panel remains a
            // dark regular material; no duplicate opaque background.
            val upper=(1f-m)*.92f
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha=upper),
                .27f to Color.Black.copy(alpha=upper*.95f),
                .43f to Color.Transparent,1f to Color.Transparent))
            drawRect(Color.Black.copy(alpha=if(captured).13f*m else .05f*m))
            if(size.width>2f&&size.height>2f){
                val rimAlpha=(.23f+.22f*amount+.08f*frame.audio).coerceIn(0f,.6f)
                val rim=Brush.verticalGradient(0f to Color.White.copy(alpha=rimAlpha*.62f),
                    .35f to Color.White.copy(alpha=rimAlpha*.12f),.78f to Color.White.copy(alpha=rimAlpha*.50f),
                    1f to Color.White.copy(alpha=rimAlpha*.90f))
                val sw=.85.dp.toPx()
                drawRoundRect(brush=rim,topLeft=Offset(sw/2,sw/2),
                    size=androidx.compose.ui.geometry.Size((size.width-sw).coerceAtLeast(1f),(size.height-sw).coerceAtLeast(1f)),
                    cornerRadius=CornerRadius((radiusPx-sw/2).coerceAtLeast(0f)),style=Stroke(sw))
            }
        })
    Box(Modifier.absoluteOffset{IntOffset(frame.left.roundToInt(),frame.top.roundToInt())}
        .requiredSize(with(density){frame.width.coerceAtLeast(1f).toDp()},with(density){frame.height.coerceAtLeast(1f).toDp()})
        .graphicsLayer{alpha=v}.then(material))
}

/** Never labels the actual launcher as refracted unless a matching screenshot was received.
 * Motion Lab uses an explicit synthetic chart for the optics test. */
class GlassPanelHost(context:Context):FrameLayout(context) {
    private var frame by mutableStateOf<GlassMotionFrame?>(null)
    private var capturedBitmap by mutableStateOf<Bitmap?>(null)
    private var launcherBitmap by mutableStateOf<Bitmap?>(null)
    private var testBitmap by mutableStateOf<Bitmap?>(null)
    private var ready=false
    private val compose=ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent {
            SideEffect{ready=true}
            Box(Modifier.fillMaxSize()){
                frame?.let{if(it.visibility>.003f)MotionGlass(it,launcherBitmap?:capturedBitmap?:testBitmap)}
            }
        }
    }
    init {
        isClickable=false;isFocusable=false;clipChildren=false;clipToPadding=false
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(compose,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
    }
    // Reduce Motion controls animation in MotionModel; it must not silently remove the material.
    fun configure(@Suppress("UNUSED_PARAMETER") settings:MotionSettings){ /* Motion settings are applied by MotionView. */ }
    fun setSnapshot(bitmap:Bitmap?){capturedBitmap=bitmap?.takeUnless{it.isRecycled}}
    fun setTestImage(bitmap:Bitmap?){if(testBitmap!==bitmap)testBitmap=bitmap}
    fun setLauncherImage(bitmap:Bitmap?){launcherBitmap=bitmap?.takeUnless{it.isRecycled}}
    fun rejectIncompatibleImage(current:GlassMotionFrame):Boolean{
        val image=capturedBitmap?:return false
        if(current.screenWidth<=0||current.screenHeight<=0)return false
        if(matchesDisplay(image,current))return false
        capturedBitmap=null
        return true
    }
    fun sourceDescription():String=when {
        frame?.let{matchesDisplay(launcherBitmap,it)}==true->"Oganesson Home (own window)"
        frame?.let{matchesDisplay(capturedBitmap,it)}==true->"authorized snapshot (single frame)"
        frame?.let{matchesDisplay(testBitmap,it)}==true->"Motion Lab image (same sampler)"
        else->"local optical field; no launcher pixels"
    }
    fun present(next:GlassMotionFrame?):Boolean{
        val available=ready&&isAttachedToWindow&&isHardwareAccelerated&&width>0&&height>0
        frame=if(available)next else null
        if(next==null){capturedBitmap=null;testBitmap=null;launcherBitmap=null}
        return available&&next!=null
    }
    override fun onDetachedFromWindow(){frame=null;capturedBitmap=null;testBitmap=null;launcherBitmap=null;ready=false;super.onDetachedFromWindow()}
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
