package dev.oganesson.intelligence

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager

/** System-owned assistant entry point. No persistent microphone, overlay or polling. */
class AssistantVoiceService : VoiceInteractionService() {
    private var destroyed = false
    override fun onReady() {
        super.onReady()
        if(destroyed) return
        // Phase 01 intentionally does not acquire screenshots or AssistStructure.
        setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT)
        current = this
    }
    override fun onShutdown() { if(current === this) current = null; super.onShutdown() }
    override fun onDestroy() { destroyed = true; if(current === this) current = null; super.onDestroy() }
    companion object {
        @Volatile private var current: AssistantVoiceService? = null
        const val EXTRA_MANUAL_MIC = "dev.oganesson.intelligence.MANUAL_MIC"
        fun isSelected(context: Context): Boolean = runCatching {
            isActiveService(context, ComponentName(context, AssistantVoiceService::class.java))
        }.getOrDefault(false)
        fun isReady(context: Context) = isSelected(context) && current != null
        /** Called only by explicit user actions; not from a boot receiver. */
        fun requestSession(context: Context, manualMic: Boolean = false): Boolean {
            if(!isReady(context)) return false
            val service = current ?: return false
            return runCatching {
                service.showSession(Bundle().apply { putBoolean(EXTRA_MANUAL_MIC,manualMic) },0)
                true
            }.getOrDefault(false)
        }
    }
}

class AssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AssistantVoiceSession(this)
}

class AssistantVoiceSession(private val sessionContext: Context) : VoiceInteractionSession(sessionContext) {
    private var surface: AssistantSurface? = null
    init { setTheme(R.style.AssistantTheme) }
    override fun onCreateContentView(): View {
        val themed = android.view.ContextThemeWrapper(sessionContext,R.style.AssistantTheme)
        return AssistantSurface(themed,false,systemFloating=true) { hide() }.also {
            surface=it
            it.onPanelModeChanged = { expanded ->
                window?.window?.let { w ->
                    val wm=sessionContext.getSystemService(WindowManager::class.java)
                    val blur=expanded && wm?.isCrossWindowBlurEnabled==true
                    if(blur)w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    else w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    w.attributes=w.attributes.apply { blurBehindRadius=if(blur)(14*sessionContext.resources.displayMetrics.density).toInt() else 0 }
                }
            }
        }
    }
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args,showFlags)
        window?.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.decorView.setBackgroundColor(Color.TRANSPARENT)
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            w.setDimAmount(0f)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
            w.setDecorFitsSystemWindows(false)
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            w.statusBarColor=Color.TRANSPARENT
            w.navigationBarColor=Color.TRANSPARENT
            w.isStatusBarContrastEnforced=false
            w.isNavigationBarContrastEnforced=false
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        // Only the session is opened. The foreground launcher/application stays behind it.
        val manual = args?.getBoolean(AssistantVoiceService.EXTRA_MANUAL_MIC,false) ?: false
        surface?.open(autoListen = !manual)
    }
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        outInsets.touchableInsets=Insets.TOUCHABLE_INSETS_REGION
        val view=surface
        val region=view?.touchableRegion() ?: Region()
        if(view!=null) {
            val offset=IntArray(2)
            view.getLocationInWindow(offset)
            region.translate(offset[0],offset[1])
        }
        outInsets.touchableRegion.set(region)
    }
    override fun onHide() { surface?.shutdown(); super.onHide() }
    override fun onDestroy() { surface?.shutdown(); surface=null; super.onDestroy() }
    override fun onBackPressed() { surface?.dismiss() ?: hide() }
    override fun onCloseSystemDialogs() { surface?.shutdown(); hide() }
}
