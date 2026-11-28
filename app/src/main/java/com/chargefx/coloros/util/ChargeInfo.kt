package com.chargefx.coloros.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs
import kotlin.math.roundToInt

/** Which logo set the HUD shows. */
enum class ChargeKind { NORMAL, VOOC, SUPER_VOOC, AIR_VOOC }

data class ChargeSnapshot(
    val level: Int,
    val watts: Float,
    val wireless: Boolean,
    val kind: ChargeKind,
    /** Text under the logo, e.g. "80W". Blank when nothing should be shown. */
    val wattageText: String
)

object ChargeInfo {

    fun read(context: Context): ChargeSnapshot {
        val battery: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val rawLevel = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val level = if (rawLevel >= 0 && scale > 0) (rawLevel * 100f / scale).roundToInt().coerceIn(0, 100) else 0
        val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val wireless = plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0
        val volts = (battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f // mV -> V

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val currentRaw = abs(bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toLong())
        // Most devices report microamps, a few report milliamps.
        val amps = if (currentRaw > 20_000L) currentRaw / 1_000_000f else currentRaw / 1_000f
        val watts = (amps * volts).coerceIn(0f, 400f)

        val kind = when (Prefs.style(context)) {
            StyleMode.SUPER_VOOC -> ChargeKind.SUPER_VOOC
            StyleMode.VOOC -> ChargeKind.VOOC
            StyleMode.NORMAL -> ChargeKind.NORMAL
            StyleMode.AUTO -> when {
                wireless && watts >= 10f -> ChargeKind.AIR_VOOC
                watts >= 30f -> ChargeKind.SUPER_VOOC
                watts >= 15f -> ChargeKind.VOOC
                else -> ChargeKind.NORMAL
            }
        }

        val custom = Prefs.wattageLabel(context).trim()
        val wattText = when {
            custom.isNotEmpty() -> custom
            kind != ChargeKind.NORMAL && watts >= 1f -> "${watts.roundToInt()}W"
            else -> ""
        }
        return ChargeSnapshot(level, watts, wireless, kind, wattText)
    }
}
