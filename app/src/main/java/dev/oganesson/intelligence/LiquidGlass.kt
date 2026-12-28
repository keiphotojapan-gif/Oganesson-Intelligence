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

/** Only the app-owned local optical environment is sampled in a system session.
 * Never imply that another application's compositor buffers are available to Compose. */
@Composable private fun rememberPrismEnvironment(): Backdrop = rememberCanvasBackdrop {
    drawRect(Brush.verticalGradient(listOf(
        Color(0x33080A0E), Color(0x554F535B), Color(0x337C8088), Color(0x22595D64)
    )))
}

@Composable fun RegularGlassPanel(modifier: Modifier = Modifier, intensity: Float = .7f, reduced: Boolean = false) {
    val environment=rememberPrismEnvironment()
    val amount=intensity.coerceIn(0f,1f)
    val material=if(reduced) {
        modifier.clip(RoundedCornerShape(31.dp)).background(Color(0xF21C1C20))
    } else {
        modifier.drawBackdrop(
            backdrop=environment,
            shape={RoundedCornerShape(31.dp)},
            effects={
                vibrancy()
                blur((8f+4f*amount).dp.toPx())
                lens((14f+6f*amount).dp.toPx(),(18f+10f*amount).dp.toPx())
            },
            onDrawSurface={drawRect(Color(0xD0141519).copy(alpha=.75f+.09f*(1f-amount)))}
        )
    }
    Box(material)
}

/** Decorative view only, with no hit targets or additional accessibility nodes. */
class GlassPanelHost(context:Context):FrameLayout(context) {
    private var intensity by mutableFloatStateOf(.7f)
    private var reduced by mutableStateOf(false)
    private val compose=ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent { RegularGlassPanel(Modifier.fillMaxSize(),intensity,reduced) }
    }
    init {
        isClickable=false;isFocusable=false
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(compose,LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT))
        alpha=0f
    }
    fun configure(settings:MotionSettings){intensity=settings.glass;reduced=settings.reduceMotion||settings.powerSaving}
    fun blend(value:Float):Float {
        val next=if(isAttachedToWindow&&isHardwareAccelerated&&width>0&&height>0)value.coerceIn(0f,1f)else 0f
        if(alpha!=next && (kotlin.math.abs(alpha-next)>.002f||next==0f||next==1f))alpha=next
        return alpha
    }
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
    val material=if(reduced)Modifier.clip(shape).background(Color(0xF229292E))else Modifier.drawBackdrop(
        backdrop=backdrop,shape={shape},
        effects={vibrancy();blur(12.dp.toPx());lens(16.dp.toPx(),24.dp.toPx())},
        onDrawSurface={drawRect(Color(0xB325252A))}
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
    val backdrop=rememberCanvasBackdrop { drawRect(Brush.horizontalGradient(listOf(Color(0xFF85858C),Color(0xFF34343A)))) }
    val scale by animateFloatAsState(if(active)1.13f else 1f,if(reduced)snap() else spring(stiffness=600f),label="sliderThumb")
    val colors=SliderDefaults.colors(thumbColor=Color.White,activeTrackColor=Color(0xFFE7E7EA),inactiveTrackColor=Color(0xFF34343A))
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
    val backdrop=rememberCanvasBackdrop{drawRect(if(checked)Color(0xFF34C759)else Color(0xFF55555C))}
    Box(Modifier.size(56.dp,48.dp).toggleable(value=checked,interactionSource=source,indication=null,role=Role.Switch,onValueChange=onCheckedChange),contentAlignment=Alignment.CenterStart) {
        Box(Modifier.size(52.dp,30.dp).clip(CircleShape).background(if(checked)Color(0xFF34C759)else Color(0xFF414148)))
        val thumb=if(active)Modifier.drawBackdrop(backdrop=backdrop,shape={CircleShape},effects={blur(2.dp.toPx());lens(5.dp.toPx(),9.dp.toPx())},onDrawSurface={drawRect(Color.White.copy(alpha=.76f))})
            else Modifier.clip(CircleShape).background(Color.White)
        Box(Modifier.offset(x=(2+22*fraction).dp).size(26.dp).then(thumb))
    }
}
