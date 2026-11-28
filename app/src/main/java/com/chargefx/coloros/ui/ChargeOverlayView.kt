package com.chargefx.coloros.ui

import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.chargefx.coloros.R
import com.chargefx.coloros.coz.CozLoader
import com.chargefx.coloros.gl.ChargeGLView
import com.chargefx.coloros.gl.RippleLayerSpec
import com.chargefx.coloros.util.Backdrop
import com.chargefx.coloros.util.ChargeKind
import com.chargefx.coloros.util.ChargeSnapshot
import com.chargefx.coloros.util.Prefs

/**
 * Full-screen overlay, three layers (bottom -> top):
 *   1. ChargeGLView   : the two .coz shaders (centre refraction ring + bottom shock-wave), transparent GL surface
 *   2. SiphonView     : optional frame sequence (only drawn when the real frames are in assets/siphon)
 *   3. HUD            : battery level (OPPOSans4.0Charge), bolt icon, charging-tech logo, wattage
 */
class ChargeOverlayView(
    context: Context,
    private val snapshot: ChargeSnapshot
) : FrameLayout(context) {

    private val ease = PathInterpolator(0.33f, 0f, 0.67f, 1f)

    // Bolt entrance: the "flash" emitter in chargeOS13.json rotates it 160 deg -> 0 with bezier(0.27, 0, 0.4, 1) over 69 frames (60 fps).
    private val boltEase = PathInterpolator(0.27f, 0f, 0.4f, 1f)
    private val boltDurationMs = 1150L

    private val glView: ChargeGLView?
    private val siphon: SiphonView?
    private val hud: LinearLayout
    private val bolt: ImageView

    var onFinished: (() -> Unit)? = null

    init {
        setBackgroundColor(Color.TRANSPARENT)

        // ---- 1. GL layer: decode the stock .coz files at runtime --------------------------------
        glView = runCatching {
            val center = CozLoader.load(context, "coz/ripple_update_density_001.coz")
            val shock = CozLoader.load(context, "coz/WaterRippleAnimation.coz")
            ChargeGLView(
                context,
                listOf(RippleLayerSpec(center), RippleLayerSpec(shock)),
                Backdrop.cached(),
                Prefs.gain(context),
                Prefs.sizeScale(context)
            ) { /* ripple timeline finished; the HUD controls the overlay lifetime */ }
        }.getOrNull()
        glView?.let { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }

        // ---- 2. Siphon frame sequence (optional) -------------------------------------------------
        siphon = if (SiphonView.isAvailable(context)) SiphonView(context).also {
            addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        } else null

        // ---- 3. HUD ------------------------------------------------------------------------------
        val font = runCatching { Typeface.createFromAsset(context.assets, "OPPOSans4.0Charge.ttf") }
            .getOrDefault(Typeface.DEFAULT_BOLD)

        hud = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            alpha = 0f
        }

        // level number + "%"
        val levelRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val level = GradientTextView(context).apply {
            typeface = font
            text = snapshot.level.toString()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, LEVEL_SP)
            includeFontPadding = false
            gravity = Gravity.CENTER
        }
        val percent = TextView(context).apply {
            typeface = font
            text = "%"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PERCENT_SP)
            includeFontPadding = false
            gravity = Gravity.BOTTOM
        }
        levelRow.addView(level, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        levelRow.addView(
            percent,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(CTX_PERCENT_TOP_DP)
                marginStart = dp(2)
            }
        )
        hud.addView(levelRow)

        // bolt + tech logo + wattage row
        val techRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        bolt = ImageView(context).apply {
            setImageResource(
                when (snapshot.kind) {
                    ChargeKind.SUPER_VOOC -> R.drawable.os15_charge_icon_super_vooc
                    ChargeKind.VOOC -> R.drawable.os15_charge_icon_vooc
                    ChargeKind.AIR_VOOC -> R.drawable.os15_charge_icon_air_vooc
                    ChargeKind.NORMAL -> R.drawable.stat_charge_normal
                }
            )
            if (snapshot.kind == ChargeKind.NORMAL) setColorFilter(Color.WHITE)
            cameraDistance = resources.displayMetrics.density * 12000f
        }
        techRow.addView(
            bolt,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                // stat_charge_normal is only 10x16dp, scale it up so it reads like the stock HUD
                if (snapshot.kind == ChargeKind.NORMAL) {
                    width = dp(16); height = dp(26)
                }
            }
        )
        if (snapshot.kind != ChargeKind.NORMAL) {
            val techCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.START
            }
            val logo = ImageView(context).apply {
                setImageResource(
                    when (snapshot.kind) {
                        ChargeKind.SUPER_VOOC -> R.drawable.os15_charge_tech_super_vooc_en
                        ChargeKind.AIR_VOOC -> R.drawable.os15_charge_tech_air_vooc_en
                        else -> R.drawable.wired_charge_vooc_logo
                    }
                )
            }
            techCol.addView(logo)
            if (snapshot.wattageText.isNotEmpty()) {
                techCol.addView(
                    TextView(context).apply {
                        text = snapshot.wattageText
                        setTextColor(Color.WHITE)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, WATTAGE_SP)
                        includeFontPadding = false
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(6)
                    }
                )
            }
            techRow.addView(
                techCol,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(5)
                }
            )
        }
        hud.addView(
            techRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)).apply { topMargin = dp(5) }
        )

        addView(hud, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    /** Starts everything. Call once the view is attached to a window. */
    fun play() {
        glView?.play()
        siphon?.play(snapshot.kind == ChargeKind.SUPER_VOOC || snapshot.kind == ChargeKind.VOOC)

        // HUD fade/scale in
        hud.scaleX = 0.9f
        hud.scaleY = 0.9f
        hud.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(450L).setInterpolator(ease).start()

        // bolt: rotateY 160 -> 0, rises into place
        bolt.rotationY = 160f
        bolt.translationY = dp(60).toFloat()
        bolt.scaleX = 0.2f
        bolt.scaleY = 0.2f
        bolt.animate().rotationY(0f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(boltDurationMs).setInterpolator(boltEase).start()

        postDelayed({ fadeOut() }, Prefs.durationMs(context).toLong())
    }

    private fun fadeOut() {
        animate().alpha(0f).setDuration(300L).withEndAction { onFinished?.invoke() }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        glView?.onResume()
    }

    override fun onDetachedFromWindow() {
        glView?.onPause()
        siphon?.stop()
        super.onDetachedFromWindow()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        // @dimen values of the stock layout are not in the extracted XML, these are tuned to match ColorOS 17.
        const val LEVEL_SP = 84f
        const val PERCENT_SP = 26f
        const val WATTAGE_SP = 12f
        const val CTX_PERCENT_TOP_DP = 12
    }
}

/** The stock "GradientColorTextView": white fading slightly towards the bottom. */
class GradientTextView(context: Context) : TextView(context) {
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.WHITE, 0xCCFFFFFF.toInt(), Shader.TileMode.CLAMP)
    }
}
