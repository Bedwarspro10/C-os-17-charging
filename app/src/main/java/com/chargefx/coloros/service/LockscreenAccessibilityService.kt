package com.chargefx.coloros.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.chargefx.coloros.util.Permissions

/**
 * Exists only to own a TYPE_ACCESSIBILITY_OVERLAY window, the one overlay type Android lets draw above the
 * keyguard. It declares canRetrieveWindowContent=false and never reads the screen.
 */
class LockscreenAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Permissions.startService(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: LockscreenAccessibilityService? = null
    }
}
