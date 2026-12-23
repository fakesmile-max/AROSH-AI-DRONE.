package com.arosh.drone

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.util.concurrent.atomic.AtomicBoolean
import android.os.Handler
import android.os.Looper

/** Single-flight detector. Caller owns input bitmap; no frame queue is retained. */
class DetectionCoordinator(
    private val intervalMs: Long = 500,
    private val detect: (Bitmap, (List<DetectionBox>) -> Unit, (Exception) -> Unit) -> Unit
) {
    private val busy = AtomicBoolean(false)
    @Volatile private var lastAcceptedMs = Long.MIN_VALUE
    @Volatile var closed = false; private set
    fun submit(bitmap: Bitmap, timestampMs: Long, onResult: (List<DetectionBox>) -> Unit = {}, onError: (Exception) -> Unit = {}): Boolean {
        if (closed || busy.get() || (lastAcceptedMs != Long.MIN_VALUE && timestampMs - lastAcceptedMs < intervalMs)) return false
        if (!busy.compareAndSet(false, true)) return false
        lastAcceptedMs = timestampMs
        try { detect(bitmap, { boxes -> finish(bitmap); if (!closed) Handler(Looper.getMainLooper()).post { if (!closed) onResult(boxes) } }, { e -> finish(bitmap); if (!closed) Handler(Looper.getMainLooper()).post { if (!closed) onError(e) } }) } catch (e: Exception) { finish(bitmap); onError(e); return false }
        return true
    }
    private fun finish(bitmap: Bitmap) { if (!bitmap.isRecycled) bitmap.recycle(); busy.set(false) }
    fun close() { closed = true }
}
data class DetectionBox(val rect: Rect, val label: String, val confidence: Float?)

class MlKitObjectDetector {
    private val detector = ObjectDetection.getClient(ObjectDetectorOptions.Builder().setDetectorMode(ObjectDetectorOptions.STREAM_MODE).enableClassification().enableMultipleObjects().build())
    fun process(bitmap: Bitmap, rotation: Int, done: (List<DetectionBox>) -> Unit, failed: (Exception) -> Unit) {
        detector.process(InputImage.fromBitmap(bitmap, rotation)).addOnSuccessListener { objects -> done(objects.map { o -> DetectionBox(o.boundingBox, o.labels.firstOrNull()?.text ?: "Object", o.labels.firstOrNull()?.confidence) }) }.addOnFailureListener(failed)
    }
    fun close() = detector.close()
}
