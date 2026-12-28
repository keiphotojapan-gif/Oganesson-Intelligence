package dev.oganesson.intelligence

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.Window

/** System-owned assistant entry point. No persistent microphone, overlay or polling. */
class AssistantVoiceService : VoiceInteractionService() {
    private var destroyed = false
    override fun onReady() {
        super.onReady()
        if(destroyed) return
        current = this
        refreshContextPolicy()
    }
    private fun refreshContextPolicy(){
        val consent=MotionPreferences(this).load().assistGlassSnapshot
        // AOSP AssistDataRequester gates screenshots on the assist-data request too.
        // Enable both only after the new, explicit consent. Never override user policy.
        setDisabledShowContext(AssistBackdropPolicy.disabledFlags(consent))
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
        fun refreshGlassConsent(context:Context){if(isSelected(context))runCatching{current?.refreshContextPolicy()}}
        /** Called only by explicit user actions; not from a boot receiver. */
        fun requestSession(context: Context, manualMic: Boolean = false): Boolean {
            if(!isReady(context)) return false
            val service = current ?: return false
            return runCatching {
                service.refreshContextPolicy()
                val flags=AssistBackdropPolicy.requestFlags(MotionPreferences(context).load().assistGlassSnapshot)
                service.showSession(Bundle().apply { putBoolean(EXTRA_MANUAL_MIC,manualMic) },flags)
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
    private val compositionOwner=AssistantCompositionOwner()
    private var acceptSnapshot=false
    private var sessionVisible=false
    private val snapshotHandler=Handler(Looper.getMainLooper())
    private val snapshotTimeout=Runnable {
        if(acceptSnapshot){
            acceptSnapshot=false
            AssistBackdropDiagnostics.set(sessionContext,AssistBackdropStatus.TIMEOUT)
        }
    }
    private fun closeSnapshotRequest(){
        acceptSnapshot=false;sessionVisible=false;snapshotHandler.removeCallbacks(snapshotTimeout)
    }
    init { setTheme(R.style.AssistantTheme) }
    override fun onCreateContentView(): View {
        val themed = android.view.ContextThemeWrapper(sessionContext,R.style.AssistantTheme)
        return AssistantSurface(themed,false,systemFloating=true) { hide() }.also {
            surface=it
            compositionOwner.install(it)
            window?.window?.decorView?.let { decor->compositionOwner.install(decor) }
            // Never blur the whole launcher: the new material is localized to the panel.
            it.onPanelModeChanged = { _ ->
                window?.window?.let { w ->
                    w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    w.attributes=w.attributes.apply { blurBehindRadius=0 }
                }
            }
        }
    }
    override fun onShow(args: Bundle?, showFlags: Int) {
        window?.window?.decorView?.let { compositionOwner.install(it) }
        compositionOwner.start()
        // Never replace the already displayed image with a second capture of our UI.
        val firstShow=!sessionVisible
        if(firstShow){
            val initial=AssistBackdropPolicy.initial(
                MotionPreferences(sessionContext).load().assistGlassSnapshot,
                showFlags,userDisabledShowContext
            )
            AssistBackdropDiagnostics.set(sessionContext,initial)
            acceptSnapshot=initial==AssistBackdropStatus.WAITING
            sessionVisible=true
            if(acceptSnapshot)snapshotHandler.postDelayed(snapshotTimeout,5000L)
        }else{
            acceptSnapshot=false
            snapshotHandler.removeCallbacks(snapshotTimeout)
        }
        super.onShow(args,showFlags)
        window?.window?.let { w ->
            compositionOwner.install(w.decorView)
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.decorView.setBackgroundColor(Color.TRANSPARENT)
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            w.setDimAmount(0f)
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
            EdgeToEdgeAssistantWindow.apply(w)
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        // Only the session is opened. The foreground launcher/application stays behind it.
        val manual = args?.getBoolean(AssistantVoiceService.EXTRA_MANUAL_MIC,false) ?: false
        surface?.open(autoListen = !manual)
        surface?.post { surface?.requestApplyInsets() }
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
    override fun onHandleAssist(state:VoiceInteractionSession.AssistState) {
        // Android may deliver structure/content as part of its required assist request.
        // Do not inspect, extract, persist, log, transmit or use any of that data.
    }
    override fun onHandleScreenshot(screenshot:Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if(!sessionVisible||!acceptSnapshot)return
        acceptSnapshot=false;snapshotHandler.removeCallbacks(snapshotTimeout)
        if(!MotionPreferences(sessionContext).load().assistGlassSnapshot){
            AssistBackdropDiagnostics.set(sessionContext,AssistBackdropStatus.OFF);return
        }
        val disabled=userDisabledShowContext
        if(disabled and SHOW_WITH_SCREENSHOT !=0){
            AssistBackdropDiagnostics.set(sessionContext,AssistBackdropStatus.SYSTEM_DISABLED);return
        }
        if(disabled and SHOW_WITH_ASSIST !=0){
            AssistBackdropDiagnostics.set(sessionContext,AssistBackdropStatus.CONTEXT_DISABLED);return
        }
        // One system-provided frame, no persistence, transmission, OCR or AI use.
        val accepted=surface?.setGlassSnapshot(screenshot)==true
        AssistBackdropDiagnostics.set(sessionContext,
            if(accepted)AssistBackdropStatus.RECEIVED else AssistBackdropStatus.NO_IMAGE)
    }
    override fun onHide() { closeSnapshotRequest();surface?.shutdown();compositionOwner.stop();super.onHide() }
    override fun onDestroy() { closeSnapshotRequest();surface?.shutdown();surface=null;compositionOwner.destroy();super.onDestroy() }
    override fun onBackPressed() { acceptSnapshot=false;snapshotHandler.removeCallbacks(snapshotTimeout);surface?.dismiss() ?: hide() }
    override fun onCloseSystemDialogs() { closeSnapshotRequest();surface?.shutdown(); hide() }
}
