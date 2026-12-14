package com.gesturebridge.app

import android.content.Context
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import java.io.File
import kotlin.math.max
import kotlin.math.sqrt

class Sample(val label: String, val f: FloatArray)
class Prediction(val label: String?, val confidence: Float)

/**
 * Tiny on-device classifier: k-Nearest-Neighbours over normalised hand landmarks.
 * Gestures are taught by the user inside the app (no dataset needed for the prototype).
 * Samples are stored locally in files/gestures.csv. No internet involved.
 */
class GestureClassifier(context: Context) {
    private val file = File(context.filesDir, "gestures.csv")
    private val samples = mutableListOf<Sample>()

    init { load() }

    companion object {
        const val K = 5
        const val MAX_DIST = 0.9f   // nearest sample further than this => "unknown"
        const val MIN_VOTE = 0.6f   // at least 60% of the K neighbours must agree

        /** 21 landmarks -> 63 numbers, translation- and scale-invariant, hand-mirror aware. */
        fun normalize(lm: List<NormalizedLandmark>, hand: String?): FloatArray {
            val sign = if (hand == "Left") -1f else 1f
            val wx = lm[0].x(); val wy = lm[0].y(); val wz = lm[0].z()
            val out = FloatArray(63)
            var maxD = 1e-6f
            for (i in 0 until 21) {
                val dx = (lm[i].x() - wx) * sign
                val dy = lm[i].y() - wy
                val dz = lm[i].z() - wz
                out[3 * i] = dx; out[3 * i + 1] = dy; out[3 * i + 2] = dz
                maxD = max(maxD, sqrt(dx * dx + dy * dy + dz * dz))
            }
            for (i in out.indices) out[i] /= maxD
            return out
        }
    }

    fun counts(): Map<String, Int> = samples.groupingBy { it.label }.eachCount()

    fun addAll(label: String, feats: List<FloatArray>) {
        feats.forEach { samples.add(Sample(label, it)) }
        save()
    }

    fun remove(label: String) {
        samples.removeAll { it.label == label }
        save()
    }

    fun predict(f: FloatArray): Prediction {
        if (samples.isEmpty()) return Prediction(null, 0f)
        val nearest = samples.map { it to dist(it.f, f) }.sortedBy { it.second }.take(K)
        val groups = nearest.groupBy { it.first.label }
        val best = groups.maxByOrNull { it.value.size } ?: return Prediction(null, 0f)
        val vote = best.value.size.toFloat() / nearest.size
        val d = best.value.minOf { it.second }
        val conf = (vote * (1f - d / MAX_DIST)).coerceIn(0f, 1f)
        return if (d > MAX_DIST || vote < MIN_VOTE) Prediction(null, conf) else Prediction(best.key, conf)
    }

    private fun dist(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) { val d = a[i] - b[i]; s += d * d }
        return sqrt(s)
    }

    private fun save() {
        file.printWriter().use { w ->
            samples.forEach { s -> w.println(s.label + "," + s.f.joinToString(",")) }
        }
    }

    private fun load() {
        if (!file.exists()) return
        file.forEachLine { line ->
            val p = line.split(",")
            if (p.size == 64) samples.add(Sample(p[0], FloatArray(63) { p[it + 1].toFloat() }))
        }
    }
}
