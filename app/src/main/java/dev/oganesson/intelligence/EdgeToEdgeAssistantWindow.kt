package dev.oganesson.intelligence

import android.graphics.Color
import android.view.View
import android.view.Window
import android.view.WindowManager

/** Extend our own transparent window, without hiding any system bars. */
object EdgeToEdgeAssistantWindow {
    @Suppress("DEPRECATION")
    fun apply(window:Window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        window.setDecorFitsSystemWindows(false)
        window.attributes=window.attributes.apply {
            layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            setFitInsetsTypes(0)
            setFitInsetsSides(0)
            setFitInsetsIgnoringVisibility(false)
        }
        window.decorView.systemUiVisibility=window.decorView.systemUiVisibility or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        window.statusBarColor=Color.TRANSPARENT
        window.navigationBarColor=Color.TRANSPARENT
        window.isStatusBarContrastEnforced=false
        window.isNavigationBarContrastEnforced=false
        window.decorView.requestApplyInsets()
    }
}
