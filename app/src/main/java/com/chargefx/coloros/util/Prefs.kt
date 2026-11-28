package com.chargefx.coloros.util

import android.content.Context
import android.content.SharedPreferences

enum class StyleMode(val label: String) {
    AUTO("Auto (by wattage)"),
    SUPER_VOOC("SuperVOOC"),
    VOOC("VOOC"),
    NORMAL("Normal")
}

object Prefs {
    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("chargefx", Context.MODE_PRIVATE)

    fun enabled(c: Context) = sp(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()

    fun lockscreen(c: Context) = sp(c).getBoolean("lockscreen", true)
    fun setLockscreen(c: Context, v: Boolean) = sp(c).edit().putBoolean("lockscreen", v).apply()

    fun wakeScreen(c: Context) = sp(c).getBoolean("wake", false)
    fun setWakeScreen(c: Context, v: Boolean) = sp(c).edit().putBoolean("wake", v).apply()

    fun style(c: Context): StyleMode =
        StyleMode.values().getOrElse(sp(c).getInt("style", 0)) { StyleMode.AUTO }
    fun setStyle(c: Context, v: StyleMode) = sp(c).edit().putInt("style", v.ordinal).apply()

    /** How long the HUD stays on screen (the ripple itself is 2 s, as authored in the .coz). */
    fun durationMs(c: Context) = sp(c).getInt("durationMs", 4500)
    fun setDurationMs(c: Context, v: Int) = sp(c).edit().putInt("durationMs", v).apply()

    /** Glow / lens brightness multiplier. */
    fun gain(c: Context) = sp(c).getFloat("gain", 1f)
    fun setGain(c: Context, v: Float) = sp(c).edit().putFloat("gain", v).apply()

    /** Multiplies the density declared in the .coz files (ripple size). */
    fun sizeScale(c: Context) = sp(c).getFloat("sizeScale", 1f)
    fun setSizeScale(c: Context, v: Float) = sp(c).edit().putFloat("sizeScale", v).apply()

    /** Text shown under the logo, e.g. "125W". Empty = measured wattage. */
    fun wattageLabel(c: Context) = sp(c).getString("wattageLabel", "") ?: ""
    fun setWattageLabel(c: Context, v: String) = sp(c).edit().putString("wattageLabel", v).apply()

    /** Wallpaper picked by the user for real refraction. Empty = try the system wallpaper. */
    fun backdropUri(c: Context) = sp(c).getString("backdropUri", "") ?: ""
    fun setBackdropUri(c: Context, v: String) = sp(c).edit().putString("backdropUri", v).apply()
}
