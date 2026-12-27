package dev.oganesson.intelligence

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.View
import android.view.WindowManager

class AssistantVoiceService : VoiceInteractionService()

class AssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AssistantVoiceSession(this)
}

class AssistantVoiceSession(private val sessionContext: Context) : VoiceInteractionSession(sessionContext) {
    private var surface: AssistantSurface? = null
    override fun onCreate() { super.onCreate(); setTheme(R.style.AssistantTheme) }
    override fun onCreateContentView(): View = AssistantSurface(sessionContext,false) { hide() }.also { surface=it }
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args,showFlags)
        window?.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDecorFitsSystemWindows(false)
            w.statusBarColor=Color.TRANSPARENT
            w.navigationBarColor=Color.TRANSPARENT
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        surface?.open()
    }
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        outInsets.touchableInsets=Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(surface?.touchableRegion() ?: android.graphics.Region())
    }
    override fun onHide() { surface?.shutdown(); super.onHide() }
    override fun onDestroy() { surface?.shutdown(); surface=null; super.onDestroy() }
    override fun onBackPressed() { surface?.dismiss() ?: hide() }
}
