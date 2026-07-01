package com.manorma.dailypilot.vision

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device OCR via ML Kit. This is the "vision" half of the app's quick-capture flow:
 * snap a photo of a whiteboard, sticky note, or receipt and turn it into raw text that
 * the [com.manorma.dailypilot.llm.ClaudeApiClient] can then structure into one or more tasks.
 *
 * Runs fully on-device (no network round-trip, no image ever leaves the phone for this step).
 */
@Singleton
class TextRecognitionService @Inject constructor() {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Returns the recognized block text, or an empty string if nothing was detected. */
    suspend fun recognizeText(bitmap: Bitmap, rotationDegrees: Int = 0): String {
        val image = InputImage.fromBitmap(bitmap, rotationDegrees)
        val result = recognizer.process(image).await()
        return result.text
    }
}
