package com.chargefx.coloros.gl

/**
 * The stock ColorOS fragment shaders were written for SystemUI's own compositor: they sample the layer
 * underneath ("u_input" / "u_bg") and write the final opaque pixel. A third-party overlay cannot read
 * what other windows draw, so the output stage is replaced by a premultiplied-alpha overlay stage.
 *
 * EVERYTHING that makes the effect (rippleGradient, the refraction normal, the rotating angular mask, the
 * RGB split) is left byte-for-byte as shipped. Only these edits are made:
 *
 *  1. declare two extra uniforms (u_hasBg, u_gain)
 *  2. normalize(radial_direction) -> safe divide      (NaN at the exact ripple centre on some GPUs)
 *  3. sqrt(1 - ...)               -> sqrt(max(0, ...)) (NaN guard)
 *  4. atan(y / x)                 -> atan(y, max(x, eps)) (division by zero on the rotated axis)
 *  5. the last "fragColor = texture(...) + vec4(col * a, 1.0) * mask;" -> overlay compositing
 */
object ShaderPatcher {

    class Result(
        val source: String,
        /** Name of the background sampler declared by the stock shader ("u_input" or "u_bg"). */
        val samplerName: String,
        val applied: List<String>,
        val skipped: List<String>
    )

    private val samplerRegex = Regex("""uniform\s+sampler2D\s+(\w+)\s*;""")
    private val finalColorRegex =
        Regex("""fragColor\s*=\s*texture\(\s*(\w+)\s*,\s*uv\s*\)\s*\+\s*vec4\(\s*col\s*\*\s*uColorFullAlpha\s*,\s*1\.0\s*\)\s*\*\s*mask\s*;""")

    /** How strongly the "fake lens" shading shows when there is no wallpaper to refract. */
    private const val LENS_GAIN = "7.0"

    fun patch(fs: String): Result {
        val applied = ArrayList<String>()
        val skipped = ArrayList<String>()
        var src = fs.replace("\r\n", "\n")

        val sampler = samplerRegex.find(src)?.groupValues?.get(1) ?: "u_input"

        // 1. extra uniforms
        if (src.contains("precision highp float;")) {
            src = src.replace(
                "precision highp float;",
                "precision highp float;\nuniform float u_hasBg;\nuniform float u_gain;"
            )
            applied += "extra uniforms"
        } else skipped += "extra uniforms"

        // 2. normalize guard
        val norm = "vec2 p = normalize(radial_direction);"
        if (src.contains(norm)) {
            src = src.replace(norm, "vec2 p = radial_direction / max(dist, 0.0001);")
            applied += "normalize guard"
        } else skipped += "normalize guard"

        // 3. sqrt guard
        val sq = "float c2 = sqrt(1.0 - square(REFRACTION_COEFFICIENT) * (1.0 - square(c1)));"
        if (src.contains(sq)) {
            src = src.replace(
                sq,
                "float c2 = sqrt(max(0.0, 1.0 - square(REFRACTION_COEFFICIENT) * (1.0 - square(c1))));"
            )
            applied += "sqrt guard"
        } else skipped += "sqrt guard"

        // 4. atan guard
        val at = "atan(buv.y/buv.x)"
        if (src.contains(at)) {
            src = src.replace(at, "atan(buv.y, max(buv.x, 0.0001))")
            applied += "atan guard"
        } else skipped += "atan guard"

        // 5. overlay compositing
        val m = finalColorRegex.find(src)
        if (m != null) {
            val s = m.groupValues[1]
            src = src.replaceRange(m.range, overlayStage(s))
            applied += "overlay compositing"
        } else skipped += "overlay compositing"

        return Result(src, sampler, applied, skipped)
    }

    /**
     * Premultiplied overlay output (blend: ONE, ONE_MINUS_SRC_ALPHA).
     *
     *   glow  = col * uColorFullAlpha * mask   -> the RGB-split rainbow light the stock shader ADDS.
     *                                             positive lobes are added (alpha 0 = additive on screen),
     *                                             negative lobes darken (black with alpha).
     *   refr  = wallpaper sampled at the refracted uv (only if a wallpaper bitmap is available)
     *   lens  = without a wallpaper, the same refraction vector is turned into light/dark edge shading,
     *           so the glass-like crescent is still visible on top of ANY screen content.
     */
    private fun overlayStage(sampler: String): String = """
    {
        vec3 glow = col * uColorFullAlpha * mask * u_gain;
        vec2 disp = refracted.xz * mask;
        float dispPx = length(disp * u_resolution);
        vec3 refr = vec3(0.0);
        float w = 0.0;
        float lens = 0.0;
        if (u_hasBg > 0.5) {
            refr = texture($sampler, clamp(uv, 0.001, 0.999)).rgb;
            w = clamp(dispPx / 10.0, 0.0, 1.0) * 0.9;
        } else {
            lens = dot(disp, vec2(0.7071, 0.7071)) * $LENS_GAIN * u_gain;
        }
        vec3 add = max(glow, vec3(0.0)) + vec3(max(lens, 0.0));
        float dark = clamp(max(max(-glow.r, -glow.g), -glow.b) + max(-lens, 0.0), 0.0, 1.0);
        float a = clamp(w + dark * (1.0 - w), 0.0, 1.0);
        fragColor = vec4(clamp(refr * w + add, 0.0, 1.0), a);
    }
    """.trimIndent()
}
