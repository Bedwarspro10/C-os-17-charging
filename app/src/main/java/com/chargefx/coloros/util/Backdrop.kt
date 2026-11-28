package com.chargefx.coloros.util

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.core.net.toUri

/**
 * The stock shader refracts the screen behind it. An overlay cannot read other windows, so we refract the
 * wallpaper instead (picked by the user, or the system wallpaper when Android lets us read it).
 * If neither is available the overlay falls back to the shader's "lens shading" mode, which still looks right
 * over any content.
 *
 * The bitmap is centre-cropped to the screen aspect and flipped vertically (OpenGL's v axis points up).
 */
object Backdrop {
    @Volatile private var cached: Bitmap? = null
    @Volatile private var cachedKey = ""

    fun cached(): Bitmap? = cached

    /** Call on a background thread. */
    fun refresh(context: Context, screenW: Int, screenH: Int) {
        val key = "${Prefs.backdropUri(context)}|$screenW|$screenH"
        if (key == cachedKey && cached != null) return
        val src = loadSource(context, screenW, screenH)
        cached = src?.let { prepare(it, screenW, screenH) }
        cachedKey = key
    }

    fun clear() {
        cached = null
        cachedKey = ""
    }

    private fun loadSource(context: Context, screenW: Int, screenH: Int): Bitmap? {
        val uriString = Prefs.backdropUri(context)
        if (uriString.isNotEmpty()) {
            decodeUri(context, uriString.toUri(), screenW)?.let { return it }
        }
        // System wallpaper: needs storage access on some Android versions, so failure is normal.
        return runCatching {
            val d = WallpaperManager.getInstance(context).drawable ?: return null
            val w = d.intrinsicWidth.coerceAtLeast(1)
            val h = d.intrinsicHeight.coerceAtLeast(1)
            val scale = (screenW.toFloat() / w).coerceAtMost(1f)
            val bmp = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            d.setBounds(0, 0, bmp.width, bmp.height)
            d.draw(c)
            bmp
        }.getOrNull()
    }

    private fun decodeUri(context: Context, uri: Uri, targetW: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()

    /** Centre-crop to the screen aspect, limit to 1080 px wide, flip vertically for GL. */
    private fun prepare(src: Bitmap, screenW: Int, screenH: Int): Bitmap {
        val outW = minOf(screenW, 1080)
        val outH = (outW * screenH.toFloat() / screenW).toInt().coerceAtLeast(1)
        val targetAspect = screenW.toFloat() / screenH
        val srcAspect = src.width.toFloat() / src.height
        val crop = if (srcAspect > targetAspect) {
            val cw = (src.height * targetAspect).toInt()
            Rect((src.width - cw) / 2, 0, (src.width + cw) / 2, src.height)
        } else {
            val ch = (src.width / targetAspect).toInt()
            Rect(0, (src.height - ch) / 2, src.width, (src.height + ch) / 2)
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val flip = Matrix().apply {
            postScale(1f, -1f)
            postTranslate(0f, outH.toFloat())
        }
        canvas.concat(flip)
        canvas.drawBitmap(src, crop, Rect(0, 0, outW, outH), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }
}
