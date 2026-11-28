package com.chargefx.coloros.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.View

/**
 * Plays the "kgd_wired_charging_*_siphon_*" frame sequence: fade-in once, then loop.
 *
 * The frames in Charging_Ring_Extracted.zip are 1x1 pixel placeholders (the extraction tool stripped them),
 * so this layer stays OFF until real frames are copied into  app/src/main/assets/siphon/ :
 *     kgd_wired_charging_normal_siphon_fadein_0..29.webp
 *     kgd_wired_charging_normal_siphon_loop_1..90.webp
 *     kgd_wired_charging_vooc_siphon_loop_*.webp
 * File order is read from the numeric suffix, nothing is hard-coded.
 */
class SiphonView(context: Context) : View(context) {

    private val worker = HandlerThread("siphon-decoder").apply { start() }
    private val bg = Handler(worker.looper)
    private val ui = Handler(Looper.getMainLooper())

    @Volatile private var current: Bitmap? = null
    private var running = false
    private val dst = Rect()

    private var fadeIn: List<String> = emptyList()
    private var loop: List<String> = emptyList()
    private var index = 0
    private var inFade = true

    fun play(vooc: Boolean) {
        val names = context.assets.list(DIR)?.toList().orEmpty()
        val kind = if (vooc) "vooc" else "normal"
        fadeIn = ordered(names, "kgd_wired_charging_${kind}_siphon_fadein_")
        loop = ordered(names, "kgd_wired_charging_${kind}_siphon_loop_")
        if (loop.isEmpty()) loop = ordered(names, "kgd_wired_charging_normal_siphon_loop_")
        if (fadeIn.isEmpty() && loop.isEmpty()) return
        inFade = fadeIn.isNotEmpty()
        index = 0
        running = true
        tick()
    }

    fun stop() {
        running = false
        bg.removeCallbacksAndMessages(null)
        ui.removeCallbacksAndMessages(null)
        worker.quitSafely()
    }

    private fun tick() {
        if (!running) return
        val list = if (inFade) fadeIn else loop
        val name = list[index]
        bg.post {
            val bmp = runCatching {
                context.assets.open("$DIR/$name").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            ui.post {
                if (!running) return@post
                current = bmp
                invalidate()
            }
        }
        index++
        if (index >= list.size) {
            index = 0
            inFade = false
            if (loop.isEmpty()) { running = false; return }
        }
        ui.postDelayed({ tick() }, FRAME_MS)
    }

    override fun onDraw(canvas: Canvas) {
        val b = current ?: return
        dst.set(0, 0, width, height)
        canvas.drawBitmap(b, null, dst, null)
    }

    private fun ordered(all: List<String>, prefix: String): List<String> =
        all.filter { it.startsWith(prefix) }
            .sortedBy { it.removePrefix(prefix).substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE }

    companion object {
        private const val DIR = "siphon"
        private const val FRAME_MS = 33L // 30 fps

        /** True only when real (bigger than a placeholder) frames are bundled. */
        fun isAvailable(context: Context): Boolean = runCatching {
            val first = context.assets.list(DIR)?.firstOrNull { it.endsWith(".webp") } ?: return false
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open("$DIR/$first").use { BitmapFactory.decodeStream(it, null, o) }
            o.outWidth > 16 && o.outHeight > 16
        }.getOrDefault(false)
    }
}
