package com.gesturebridge.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import java.util.Locale

/** Holds all app state + the recognition logic (pipeline: landmarks -> features -> classifier -> text). */
class Controller(context: Context) {
    companion object {
        const val CONF_MIN = 0.55f      // below this => rejected, nothing shown as a word
        const val STABLE_FRAMES = 8     // same gesture must persist this many frames
        const val CAPTURE_COUNT = 30
    }

    private val main = Handler(Looper.getMainLooper())
    val classifier = GestureClassifier(context)

    val conversation = mutableStateListOf<String>()
    var points by mutableStateOf<List<Pair<Float, Float>>>(emptyList())
    var current by mutableStateOf(Prediction(null, 0f))
    var handVisible by mutableStateOf(false)
    var fps by mutableIntStateOf(0)
    var latencyMs by mutableLongStateOf(0L)
    var gestureCounts by mutableStateOf(classifier.counts())
    var captureLabel by mutableStateOf<String?>(null)
    var captureProgress by mutableIntStateOf(0)

    private val captured = mutableListOf<FloatArray>()
    private var stableLabel: String? = null
    private var stableCount = 0
    private var lastCommitted: String? = null
    private var noHandFrames = 0
    private var frames = 0
    private var windowStart = SystemClock.uptimeMillis()

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
                ttsReady = true
            }
        }
    }

    /** Called from the MediaPipe thread for every processed frame. */
    fun onFrame(lm: List<NormalizedLandmark>?, hand: String?, latency: Long) {
        main.post { handle(lm, hand, latency) }
    }

    private fun handle(lm: List<NormalizedLandmark>?, hand: String?, latency: Long) {
        frames++
        val now = SystemClock.uptimeMillis()
        if (now - windowStart >= 1000) { fps = frames; frames = 0; windowStart = now }
        latencyMs = latency

        if (lm == null || lm.size < 21) {
            points = emptyList()
            noHandFrames++
            if (noHandFrames > 8) {
                handVisible = false
                current = Prediction(null, 0f)
                stableLabel = null; stableCount = 0; lastCommitted = null
            }
            return
        }
        noHandFrames = 0
        handVisible = true
        points = lm.map { it.x() to it.y() }
        val feats = GestureClassifier.normalize(lm, hand)

        // Teaching mode: collect samples instead of predicting
        val cl = captureLabel
        if (cl != null) {
            captured.add(feats)
            captureProgress = captured.size
            if (captured.size >= CAPTURE_COUNT) {
                classifier.addAll(cl, captured.toList())
                captured.clear()
                captureLabel = null
                gestureCounts = classifier.counts()
            }
            return
        }

        val p = classifier.predict(feats)
        current = p
        val label = if (p.label != null && p.confidence >= CONF_MIN) p.label else null
        if (label != null && label == stableLabel) stableCount++
        else { stableLabel = label; stableCount = if (label != null) 1 else 0 }

        // Commit once per gesture: must be stable, and different from the last committed one
        if (label != null && stableCount >= STABLE_FRAMES && label != lastCommitted) {
            conversation.add(label)
            lastCommitted = label
        }
    }

    fun startCapture(label: String) {
        captured.clear(); captureProgress = 0
        captureLabel = label.trim().replace(",", " ")
    }

    fun deleteGesture(label: String) {
        classifier.remove(label)
        gestureCounts = classifier.counts()
    }

    fun speak() {
        if (!ttsReady || conversation.isEmpty()) return
        tts?.speak(conversation.joinToString(" "), TextToSpeech.QUEUE_FLUSH, null, "gb")
    }

    fun clear() { conversation.clear(); lastCommitted = null }

    fun shutdown() { tts?.stop(); tts?.shutdown() }
}
