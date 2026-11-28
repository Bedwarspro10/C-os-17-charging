package com.chargefx.coloros

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import com.chargefx.coloros.service.ChargingService
import com.chargefx.coloros.util.Permissions
import com.chargefx.coloros.util.Prefs
import com.chargefx.coloros.util.StyleMode

/** Setup screen: permissions checklist, behaviour switches, look tuning and test buttons. */
class MainActivity : Activity() {

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(48), dp(20), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0B0D"))
            addView(root)
        })
        Permissions.startService(this)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    // ------------------------------------------------------------------------------------------------

    private fun build() {
        root.removeAllViews()

        title("Charge FX")
        subtitle("ColorOS 17 charging ripple, rendered from the stock .coz shaders")

        section("Permissions")
        permission("Display over other apps", Permissions.hasOverlay(this)) {
            startActivity(Permissions.overlayIntent(this))
        }
        permission("Accessibility (needed to draw above the lock screen)", Permissions.hasAccessibility(this)) {
            startActivity(Permissions.accessibilityIntent())
            toast("Open \"Charge FX lock screen overlay\" and turn it on")
        }
        permission("Notifications (foreground service)", Permissions.hasPostNotifications(this)) {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        permission("Unrestricted battery (keeps the listener alive)", Permissions.hasBatteryExemption(this)) {
            startActivity(Permissions.batteryIntent(this))
        }

        section("Behaviour")
        toggle("Play when the charger is connected", Prefs.enabled(this)) { Prefs.setEnabled(this, it) }
        toggle("Show on lock screen", Prefs.lockscreen(this)) { Prefs.setLockscreen(this, it) }
        toggle("Wake the screen when plugged in", Prefs.wakeScreen(this)) { Prefs.setWakeScreen(this, it) }

        section("Charging style")
        val styles = StyleMode.values()
        val current = Prefs.style(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        styles.forEach { mode ->
            row.addView(Button(this).apply {
                text = (if (mode == current) "●  " else "○  ") + mode.label
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener { Prefs.setStyle(this@MainActivity, mode); build() }
            })
        }
        root.addView(row)

        label("Wattage text under the logo (blank = measured)")
        root.addView(EditText(this).apply {
            setText(Prefs.wattageLabel(this@MainActivity))
            hint = "e.g. 125W"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setSingleLine()
            doAfterTextChanged { Prefs.setWattageLabel(this@MainActivity, it?.toString().orEmpty()) }
        })

        section("Look")
        slider("Ripple size", Prefs.sizeScale(this), 0.5f, 1.6f) { Prefs.setSizeScale(this, it) }
        slider("Glow intensity", Prefs.gain(this), 0.3f, 2.0f) { Prefs.setGain(this, it) }
        slider("Show HUD for (seconds)", Prefs.durationMs(this) / 1000f, 2f, 10f) { Prefs.setDurationMs(this, (it * 1000).toInt()) }

        section("Refraction wallpaper")
        note("The ripple bends the screen behind it. Android does not let an overlay read other windows, so pick the same image you use as lock-screen wallpaper to get real refraction. Without it the shader uses its lens-shading fallback.")
        button("Pick wallpaper image") {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
                REQ_WALLPAPER
            )
        }
        button("Use lens-shading fallback (clear wallpaper)") {
            Prefs.setBackdropUri(this, "")
            ChargingService.refreshBackdrop(this)
            toast("Cleared")
        }

        section("Test")
        button("Play now") { ChargingService.preview(this, 300L) }
        button("Play in 8 s (lock the phone, then wake it)") {
            ChargingService.preview(this, 8_000L)
            toast("Lock the phone now")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_WALLPAPER && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            Prefs.setBackdropUri(this, uri.toString())
            ChargingService.refreshBackdrop(this)
            toast("Wallpaper set")
        }
    }

    // ------------------------------------------------------------------------------------------------ ui helpers

    private fun title(t: String) = root.addView(TextView(this).apply {
        text = t; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f); typeface = Typeface.DEFAULT_BOLD
    })

    private fun subtitle(t: String) = root.addView(TextView(this).apply {
        text = t; setTextColor(Color.parseColor("#B8B8C0")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(0, 0, 0, dp(12))
    })

    private fun section(t: String) = root.addView(TextView(this).apply {
        text = t; setTextColor(Color.parseColor("#3DDC84")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(24), 0, dp(6))
    })

    private fun label(t: String) = root.addView(TextView(this).apply {
        text = t; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setPadding(0, dp(10), 0, 0)
    })

    private fun note(t: String) = root.addView(TextView(this).apply {
        text = t; setTextColor(Color.parseColor("#B8B8C0")); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setPadding(0, 0, 0, dp(6))
    })

    private fun button(t: String, onClick: () -> Unit) = root.addView(Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { onClick() }
    })

    private fun permission(name: String, granted: Boolean, onFix: () -> Unit) {
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = name; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = if (granted) "Granted" else "Grant"
                isAllCaps = false
                isEnabled = !granted
                setOnClickListener { onFix() }
            })
        })
    }

    private fun toggle(name: String, value: Boolean, onChange: (Boolean) -> Unit) {
        root.addView(Switch(this).apply {
            text = name; setTextColor(Color.WHITE); isChecked = value
            setOnCheckedChangeListener { _: CompoundButton, checked: Boolean -> onChange(checked) }
            setPadding(0, dp(8), 0, dp(8))
        })
    }

    private fun slider(name: String, value: Float, lo: Float, hi: Float, onChange: (Float) -> Unit) {
        val shown = TextView(this).apply { setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f) }
        fun render(v: Float) { shown.text = name + ": " + "%.2f".format(v) }
        render(value)
        root.addView(shown)
        val bar = SeekBar(this)
        bar.max = 1000
        bar.progress = (((value - lo) / (hi - lo)) * 1000f).toInt().coerceIn(0, 1000)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = lo + (hi - lo) * p / 1000f
                render(v)
                if (fromUser) onChange(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) = Unit
            override fun onStopTrackingTouch(s: SeekBar?) = Unit
        })
        root.addView(bar)
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQ_WALLPAPER = 77
    }
}
