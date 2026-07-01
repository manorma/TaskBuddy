package com.manorma.dailypilot.vision

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device scene/object labeling via ML Kit. Used as extra context alongside OCR text —
 * e.g. recognizing a photographed scene contains "whiteboard" or "receipt" helps the LLM
 * choose better defaults (due date, priority, category) when turning a capture into a task.
 */
@Singleton
class ImageLabelingService @Inject constructor() {

    private val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)

    suspend fun labelImage(bitmap: Bitmap, minConfidence: Float = 0.6f): List<String> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val labels = labeler.process(image).await()
        return labels.filter { it.confidence >= minConfidence }.map { it.text }
    }
}
