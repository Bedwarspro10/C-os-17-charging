package com.chargefx.coloros.coz

import kotlin.math.abs

/** CSS-style cubic-bezier(x1, y1, x2, y2) easing, exactly the curve stored in every .coz keyframe. */
object Bezier {
    fun ease(c: FloatArray, x: Float): Float {
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        val x1 = c[0]; val y1 = c[1]; val x2 = c[2]; val y2 = c[3]
        // Find the curve parameter s whose x(s) == x (monotonic for x1,x2 in 0..1) by bisection.
        var lo = 0f
        var hi = 1f
        var s = x
        for (i in 0 until 28) {
            val bx = coord(x1, x2, s)
            if (abs(bx - x) < 1e-6f) break
            if (bx < x) lo = s else hi = s
            s = (lo + hi) * 0.5f
        }
        return coord(y1, y2, s)
    }

    private fun coord(a: Float, b: Float, s: Float): Float {
        val u = 1f - s
        return 3f * u * u * s * a + 3f * u * s * s * b + s * s * s
    }
}
