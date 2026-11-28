package com.chargefx.coloros.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.chargefx.coloros.R
import com.chargefx.coloros.overlay.OverlayController
import com.chargefx.coloros.util.Backdrop
import com.chargefx.coloros.util.ChargeInfo
import com.chargefx.coloros.util.Prefs
import kotlin.concurrent.thread

/**
 * Foreground service that waits for the charger. When power is connected it reads level / wattage and asks
 * [OverlayController] to play the animation; when power is removed it dismisses it.
 *
 * ACTION_POWER_CONNECTED cannot be received through the manifest on modern Android, so the receiver is
 * registered here for as long as the service lives (it is started on boot and kept alive as a foreground service).
 */
class ChargingService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastShownAt = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> onConnected()
                Intent.ACTION_POWER_DISCONNECTED -> {
                    handler.removeCallbacksAndMessages(null)
                    OverlayController.hide()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        prewarmBackdrop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PREVIEW -> {
                val delay = intent.getLongExtra(EXTRA_DELAY_MS, 0L)
                prewarmBackdrop()
                handler.postDelayed({ play(force = true) }, delay)
            }
            ACTION_REFRESH_BACKDROP -> {
                Backdrop.clear()
                prewarmBackdrop()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ------------------------------------------------------------------------------------------------

    private fun onConnected() {
        if (!Prefs.enabled(this)) return
        val now = System.currentTimeMillis()
        if (now - lastShownAt < 2_000L) return // contact bounce
        lastShownAt = now
        // The charging current needs a moment to ramp up before the wattage is meaningful.
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ play(force = false) }, 450L)
    }

    private fun play(force: Boolean) {
        val pm = getSystemService(PowerManager::class.java)
        if (!force && !pm.isInteractive && !Prefs.wakeScreen(this)) return // screen off: ColorOS stays dark too
        if (!pm.isInteractive && (force || Prefs.wakeScreen(this))) wakeScreen(pm)
        if (!Settings.canDrawOverlays(this) && LockscreenAccessibilityService.instance == null) return
        OverlayController.show(this, ChargeInfo.read(this))
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen(pm: PowerManager) {
        runCatching {
            pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "chargefx:wake"
            ).acquire(6_000L)
        }
    }

    private fun prewarmBackdrop() {
        val dm = resources.displayMetrics
        thread(name = "chargefx-backdrop") {
            runCatching { Backdrop.refresh(applicationContext, dm.widthPixels, dm.heightPixels) }
        }
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.fgs_channel_name), NotificationManager.IMPORTANCE_MIN)
        )
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle(getString(R.string.fgs_title))
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    companion object {
        const val ACTION_PREVIEW = "com.chargefx.coloros.PREVIEW"
        const val ACTION_REFRESH_BACKDROP = "com.chargefx.coloros.REFRESH_BACKDROP"
        const val EXTRA_DELAY_MS = "delay_ms"
        private const val CHANNEL = "chargefx_service"
        private const val NOTIF_ID = 1701

        /** Plays the animation after [delayMs] (use ~6000 to lock the phone first and see the lock-screen version). */
        fun preview(context: Context, delayMs: Long) {
            val i = Intent(context, ChargingService::class.java)
                .setAction(ACTION_PREVIEW)
                .putExtra(EXTRA_DELAY_MS, delayMs)
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun refreshBackdrop(context: Context) {
            val i = Intent(context, ChargingService::class.java).setAction(ACTION_REFRESH_BACKDROP)
            runCatching { ContextCompat.startForegroundService(context, i) }
        }
    }
}
