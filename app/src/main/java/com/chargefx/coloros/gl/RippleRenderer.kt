package com.chargefx.coloros.gl

import android.graphics.Bitmap
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import com.chargefx.coloros.coz.CozEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** One .coz effect scheduled on the overlay timeline. */
class RippleLayerSpec(
    val effect: CozEffect,
    /** Seconds after plug-in when this layer starts. */
    val delay: Float = 0f
)

/**
 * Plays the stock ColorOS ripple shaders (decoded from .coz) as a transparent overlay.
 *
 * Every layer is a full-screen quad drawn with premultiplied alpha blending, so the screen underneath stays
 * visible and only the ripple light / refraction is added on top.
 */
class RippleRenderer(
    private val specs: List<RippleLayerSpec>,
    private val onFinished: () -> Unit
) : GLSurfaceView.Renderer {

    private class Compiled(val spec: RippleLayerSpec, val program: Int, val sampler: String) {
        val locations = HashMap<String, Int>()
    }

    private var compiled: List<Compiled> = emptyList()
    private var vbo = 0
    private var backdropTex = 0
    private var dummyTex = 0
    private var width = 1080
    private var height = 2400

    /** Wallpaper (already flipped for GL, cropped to the screen aspect). Uploaded on the GL thread. */
    @Volatile private var pendingBackdrop: Bitmap? = null
    @Volatile private var hasBackdrop = false

    @Volatile private var startRequested = false
    private var startNanos = 0L
    private var finishedNotified = false

    /** Brightness multiplier of the glow (Settings -> Effect intensity). */
    @Volatile var gain = 1f

    /** Multiplies the density the .coz files declare (Settings -> Effect size). */
    @Volatile var sizeScale = 1f

    private val totalDuration: Float = specs.maxOfOrNull { it.delay + it.effect.duration } ?: 0f

    fun setBackdrop(bitmap: Bitmap?) {
        pendingBackdrop = bitmap
        hasBackdrop = bitmap != null
    }

    fun start() {
        startRequested = true
    }

    // ------------------------------------------------------------------ GL lifecycle

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        backdropTex = 0
        // Quad: x, y, u, v (triangle strip)
        val quad = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f
        )
        val buf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(quad).position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)

        // 1x1 transparent texture so the sampler is always complete
        dummyTex = newTexture()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, dummyTex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.allocateDirect(4)
        )

        compiled = specs.mapNotNull { spec ->
            val patched = ShaderPatcher.patch(spec.effect.fragmentShader)
            Log.i(TAG, "${spec.effect.name}: patched [${patched.applied.joinToString()}] skipped [${patched.skipped.joinToString()}]")
            val program = buildProgram(spec.effect.vertexShader, patched.source)
            if (program == 0) null else Compiled(spec, program, patched.samplerName)
        }
        // If the GL context was lost, re-upload the wallpaper next frame.
        if (pendingBackdrop == null && hasBackdrop) hasBackdrop = false
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
        GLES30.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        if (!startRequested) return
        if (startNanos == 0L) startNanos = System.nanoTime()
        val t = (System.nanoTime() - startNanos) / 1_000_000_000f

        pendingBackdrop?.let { bmp ->
            if (backdropTex != 0) GLES30.glDeleteTextures(1, intArrayOf(backdropTex), 0)
            backdropTex = newTexture()
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, backdropTex)
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
            pendingBackdrop = null
        }

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        for (layer in compiled) {
            val lt = t - layer.spec.delay
            if (lt < 0f || lt > layer.spec.effect.duration + 0.1f) continue
            drawLayer(layer, lt)
        }

        if (t > totalDuration + 0.1f && !finishedNotified) {
            finishedNotified = true
            onFinished()
        }
    }

    // ------------------------------------------------------------------ drawing

    private fun drawLayer(layer: Compiled, lt: Float) {
        val e = layer.spec.effect
        GLES30.glUseProgram(layer.program)

        // 1. defaults stored in the .coz
        for ((name, v) in e.uniforms) setUniform(layer, name, v)

        // 2. keyframe tracks (uAmplitude, uRipples, uRadius, uMinRadius ...), cubic-bezier eased exactly like the file
        for (track in e.tracks) setUniform(layer, track.uniform, floatArrayOf(track.valueAt(lt)))

        // 3. runtime uniforms. The .coz was authored on a 1080x2400 layout; densities scale with the real width
        //    so the ripple covers the same fraction of the screen on every phone.
        val declaredDensity = e.uniforms["u_density"]?.firstOrNull() ?: 3f
        val density = declaredDensity * (width / e.layoutWidth.toFloat()) * sizeScale
        setUniform(layer, "u_time", floatArrayOf(lt))
        setUniform(layer, "u_resolution", floatArrayOf(width.toFloat(), height.toFloat()))
        setUniform(layer, "u_density", floatArrayOf(density))
        setUniform(layer, "u_hasBg", floatArrayOf(if (hasBackdrop && backdropTex != 0) 1f else 0f))
        setUniform(layer, "u_gain", floatArrayOf(gain))

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasBackdrop && backdropTex != 0) backdropTex else dummyTex)
        val samplerLoc = loc(layer, layer.sampler)
        if (samplerLoc >= 0) GLES30.glUniform1i(samplerLoc, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val aPos = GLES30.glGetAttribLocation(layer.program, "a_position")
        val aTex = GLES30.glGetAttribLocation(layer.program, "a_texCoord")
        if (aPos >= 0) {
            GLES30.glEnableVertexAttribArray(aPos)
            GLES30.glVertexAttribPointer(aPos, 2, GLES30.GL_FLOAT, false, 16, 0)
        }
        if (aTex >= 0) {
            GLES30.glEnableVertexAttribArray(aTex)
            GLES30.glVertexAttribPointer(aTex, 2, GLES30.GL_FLOAT, false, 16, 8)
        }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        if (aPos >= 0) GLES30.glDisableVertexAttribArray(aPos)
        if (aTex >= 0) GLES30.glDisableVertexAttribArray(aTex)
    }

    private fun loc(layer: Compiled, name: String): Int =
        layer.locations.getOrPut(name) { GLES30.glGetUniformLocation(layer.program, name) }

    private fun setUniform(layer: Compiled, name: String, v: FloatArray) {
        val l = loc(layer, name)
        if (l < 0) return // unused uniforms (sys_effect ...) are optimised out by the driver
        when (v.size) {
            1 -> GLES30.glUniform1f(l, v[0])
            2 -> GLES30.glUniform2f(l, v[0], v[1])
            3 -> GLES30.glUniform3f(l, v[0], v[1], v[2])
            else -> GLES30.glUniform4f(l, v[0], v[1], v[2], v[3])
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun newTexture(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val v = compile(GLES30.GL_VERTEX_SHADER, vs)
        val f = compile(GLES30.GL_FRAGMENT_SHADER, fs)
        if (v == 0 || f == 0) return 0
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        val status = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "link failed: " + GLES30.glGetProgramInfoLog(p))
            GLES30.glDeleteProgram(p)
            return 0
        }
        return p
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val status = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "shader compile failed: " + GLES30.glGetShaderInfoLog(s))
            GLES30.glDeleteShader(s)
            return 0
        }
        return s
    }

    private companion object {
        const val TAG = "ChargeFx/GL"
    }
}
