package com.chargefx.coloros.gl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper

/**
 * Transparent OpenGL ES 3.0 surface that plays the converted .coz ripple layers.
 * Must stay BEHIND the HUD views (default z-order) so the battery number draws above the ripple.
 */
class ChargeGLView(
    context: Context,
    specs: List<RippleLayerSpec>,
    backdrop: Bitmap?,
    gain: Float,
    sizeScale: Float,
    private val onFinished: () -> Unit
) : GLSurfaceView(context) {

    private val renderer = RippleRenderer(specs) {
        Handler(Looper.getMainLooper()).post { onFinished() }
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        renderer.gain = gain
        renderer.sizeScale = sizeScale
        renderer.setBackdrop(backdrop)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /** Starts the timeline at the next rendered frame (so EGL start-up time is not eaten from the animation). */
    fun play() = renderer.start()
}
