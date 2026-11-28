package com.chargefx.coloros.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import com.chargefx.coloros.service.LockscreenAccessibilityService
import com.chargefx.coloros.ui.ChargeOverlayView
import com.chargefx.coloros.util.ChargeSnapshot
import com.chargefx.coloros.util.Prefs

/**
 * Owns the single full-screen overlay window.
 *
 * Window type:
 *  - TYPE_ACCESSIBILITY_OVERLAY (needs the Charge FX accessibility service) -> drawn above the LOCK SCREEN too.
 *  - TYPE_APPLICATION_OVERLAY ("Display over other apps")                   -> above apps / home, not the keyguard.
 * The window is not focusable and not touchable, so it never steals input from the lock screen.
 */
object OverlayController {

    private val main = Handler(Looper.getMainLooper())
    private var view: ChargeOverlayView? = null
    private var windowManager: WindowManager? = null

    fun isShowing() = view != null

    fun show(context: Context, snapshot: ChargeSnapshot) {
        main.post { showOnMain(context.applicationContext, snapshot) }
    }

    fun hide() {
        main.post { removeNow() }
    }

    private fun showOnMain(appContext: Context, snapshot: ChargeSnapshot) {
        removeNow()

        val accessibility = LockscreenAccessibilityService.instance
        val useAccessibility = accessibility != null && Prefs.lockscreen(appContext)

        val windowContext: Context
        val type: Int
        if (useAccessibility) {
            windowContext = accessibility!!
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else if (Settings.canDrawOverlays(appContext)) {
            val display = appContext.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            windowContext = appContext.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            return // no permission, nothing we can draw
        }

        val wm = windowContext.getSystemService(WindowManager::class.java)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0 // draw under status bar, cutout and navigation bar
            title = "ChargeFx"
        }

        val v = ChargeOverlayView(windowContext, snapshot)
        v.onFinished = { removeNow() }
        try {
            wm.addView(v, lp)
            view = v
            windowManager = wm
            v.post { v.play() }
        } catch (t: Throwable) {
            view = null
            windowManager = null
        }
    }

    private fun removeNow() {
        val v = view ?: return
        view = null
        runCatching { windowManager?.removeViewImmediate(v) }
        windowManager = null
    }
}
