package com.gesturebridge.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker

/** Wraps MediaPipe Hand Landmarker (runs fully on-device). */
class HandLandmarkerHelper(
    context: Context,
    private val onResult: (List<NormalizedLandmark>?, String?, Long) -> Unit
) {
    var error: String? = null
        private set
    private var landmarker: HandLandmarker? = null
    @Volatile private var closed = false
    private var lastTs = 0L

    init {
        try {
            val base = BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build()
            val opts = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result, _ ->
                    val latency = SystemClock.uptimeMillis() - result.timestampMs()
                    val lms = result.landmarks().firstOrNull()
                    val hand = result.handednesses().firstOrNull()?.firstOrNull()?.categoryName()
                    onResult(lms, hand, latency)
                }
                .setErrorListener { }
                .build()
            landmarker = HandLandmarker.createFromOptions(context, opts)
        } catch (e: Exception) {
            error = "Hand model failed to load. Is app/src/main/assets/hand_landmarker.task present? (${e.message})"
        }
    }

    fun detect(proxy: ImageProxy) {
        val lm = landmarker
        try {
            if (lm == null || closed) return
            val bmp = Bitmap.createBitmap(proxy.width, proxy.height, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(proxy.planes[0].buffer)
            val m = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()) }
            val upright = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            lastTs = maxOf(SystemClock.uptimeMillis(), lastTs + 1)
            lm.detectAsync(BitmapImageBuilder(upright).build(), lastTs)
        } catch (_: Exception) {
        } finally {
            proxy.close()
        }
    }

    fun close() {
        closed = true
        try { landmarker?.close() } catch (_: Exception) {}
    }
}
