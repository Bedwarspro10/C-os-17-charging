package com.chargefx.coloros.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chargefx.coloros.util.Permissions
import com.chargefx.coloros.util.Prefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Prefs.enabled(context)) {
            Permissions.startService(context)
        }
    }
}
