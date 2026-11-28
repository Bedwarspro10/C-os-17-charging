package com.chargefx.coloros.coz

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** One keyframe. [bezier] eases the segment that STARTS at this key (verified against the stock timelines). */
class CozKey(val time: Float, val value: Float, val bezier: FloatArray)

/** One animated uniform, e.g. "uAmplitude": 0 -> 127 -> 0. Before the first key / after the last key the value holds. */
class CozTrack(val uniform: String, val keys: List<CozKey>) {
    val endTime: Float get() = keys.lastOrNull()?.time ?: 0f

    fun valueAt(t: Float): Float {
        if (keys.isEmpty()) return 0f
        if (t <= keys.first().time) return keys.first().value
        for (i in 0 until keys.size - 1) {
            val a = keys[i]
            val b = keys[i + 1]
            if (t <= b.time) {
                val span = b.time - a.time
                if (span <= 0f) return b.value
                return a.value + (b.value - a.value) * Bezier.ease(a.bezier, (t - a.time) / span)
            }
        }
        return keys.last().value
    }
}

/** A decoded .coz effect: GLSL ES 3.00 shaders + uniform defaults + keyframe timeline. */
class CozEffect(
    val name: String,
    val vertexShader: String,
    val fragmentShader: String,
    val layoutWidth: Int,
    val layoutHeight: Int,
    /** Uniform defaults from the file (floats, vec2 ...). Animated uniforms override these. */
    val uniforms: Map<String, FloatArray>,
    val tracks: List<CozTrack>,
    /** Seconds until every keyframe track has finished. */
    val duration: Float
)

/**
 * Reader for Oppo ".coz" effects.
 *
 * Container: ZIP(store) -> entry "data" -> "CO" + base64(JSON). The JSON ("SampleScene") has
 *   animators[0].animLines[]  : keyframe tracks ("Ripple.uAmplitude" ...)
 *   layers[0].render[0]       : { vs, fs, uniforms[] }
 */
object CozLoader {

    fun load(context: Context, assetPath: String): CozEffect {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        return decode(bytes, assetPath.substringAfterLast('/').removeSuffix(".coz"))
    }

    fun decode(zipBytes: ByteArray, fallbackName: String): CozEffect {
        val payload = readDataEntry(zipBytes)
        val text = String(payload, Charsets.UTF_8).trim()
        require(text.startsWith("CO")) { "Not a .coz payload (missing CO header)" }
        val json = JSONObject(String(Base64.decode(text.substring(2), Base64.DEFAULT), Charsets.UTF_8))

        val layer = json.getJSONArray("layers").getJSONObject(0)
        val layout = layer.optJSONArray("layout")
        val render = layer.getJSONArray("render").getJSONObject(0)

        val uniforms = LinkedHashMap<String, FloatArray>()
        val ua = render.optJSONArray("uniforms") ?: JSONArray()
        for (i in 0 until ua.length()) {
            val u = ua.getJSONObject(i)
            val name = u.getString("uniformName")
            val values: FloatArray = if (u.has("value")) {
                floatArrayOf(u.getDouble("value").toFloat())
            } else {
                listOf("x", "y", "z", "w").filter { u.has(it) }.map { u.getDouble(it).toFloat() }.toFloatArray()
            }
            if (values.isNotEmpty()) uniforms[name] = values
        }

        // Timeline: the top-level animator is the one the editor saved last; the per-node one is a legacy copy.
        val animators = json.optJSONArray("animators")?.takeIf { it.length() > 0 }
            ?: layer.optJSONArray("animators")
        val tracks = ArrayList<CozTrack>()
        var duration = 0f
        if (animators != null && animators.length() > 0) {
            val lines = animators.getJSONObject(0).optJSONArray("animLines") ?: JSONArray()
            for (i in 0 until lines.length()) {
                val line = lines.getJSONObject(i)
                if (line.optString("type") == "event") continue
                val keysJson = line.optJSONObject("animKeys")?.optJSONArray("value") ?: continue
                val keys = ArrayList<CozKey>()
                for (k in 0 until keysJson.length()) {
                    val kj = keysJson.getJSONObject(k)
                    val bz = kj.optJSONArray("bezier")
                    val curve = if (bz != null && bz.length() >= 4) {
                        floatArrayOf(
                            bz.getDouble(0).toFloat(), bz.getDouble(1).toFloat(),
                            bz.getDouble(2).toFloat(), bz.getDouble(3).toFloat()
                        )
                    } else floatArrayOf(0.33f, 0f, 0.67f, 1f)
                    keys += CozKey(kj.getDouble("time").toFloat(), kj.getDouble("value").toFloat(), curve)
                }
                if (keys.isEmpty()) continue
                keys.sortBy { it.time }
                // "Ripple.uAmplitude" -> "uAmplitude"
                val key = line.optString("key")
                val uniform = key.substringAfterLast('.').ifBlank { line.optString("name").substringAfterLast('.') }
                val track = CozTrack(uniform, keys)
                tracks += track
                duration = maxOf(duration, track.endTime)
            }
        }

        return CozEffect(
            name = json.optString("name", fallbackName),
            vertexShader = render.getString("vs"),
            fragmentShader = render.getString("fs"),
            layoutWidth = layout?.optInt(2, 1080) ?: 1080,
            layoutHeight = layout?.optInt(3, 2400) ?: 2400,
            uniforms = uniforms,
            tracks = tracks,
            duration = duration
        )
    }

    private fun readDataEntry(zipBytes: ByteArray): ByteArray {
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.name == "data") return zis.readBytes()
            }
        }
        error("No \"data\" entry in .coz")
    }
}
