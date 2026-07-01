package com.manorma.dailypilot.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Represents everything the assistant needs to know about the current listening session. */
sealed interface SpeechEvent {
    data object ReadyForSpeech : SpeechEvent
    data object BeginningOfSpeech : SpeechEvent
    /** Live, not-yet-final transcript — great for showing "typing"-style feedback in the UI. */
    data class PartialTranscript(val text: String) : SpeechEvent
    /** The recognizer has committed to a final transcript for this utterance. */
    data class FinalTranscript(val text: String) : SpeechEvent
    data class Error(val message: String, val code: Int) : SpeechEvent
    data object EndOfSpeech : SpeechEvent
}

/**
 * Thin, coroutine-friendly wrapper around Android's built-in [SpeechRecognizer]
 * (on-device where the OEM supports it, cloud-backed otherwise). [SpeechRecognizer]
 * requires all calls to originate on the main thread, so every entry point here
 * hops onto a main-thread [Handler] regardless of the caller's dispatcher.
 */
@Singleton
class SpeechRecognitionManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null

    val isRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Starts one listening session and emits [SpeechEvent]s until the recognizer
     * reports end-of-speech/error or the collecting coroutine is cancelled.
     */
    fun listen(languageTag: String = Locale.getDefault().toLanguageTag()): Flow<SpeechEvent> = callbackFlow {
        mainHandler.post {
            val sr = SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    trySend(SpeechEvent.ReadyForSpeech)
                }

                override fun onBeginningOfSpeech() {
                    trySend(SpeechEvent.BeginningOfSpeech)
                }

                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    trySend(SpeechEvent.EndOfSpeech)
                }

                override fun onError(error: Int) {
                    trySend(SpeechEvent.Error(errorMessage(error), error))
                    close()
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    trySend(SpeechEvent.FinalTranscript(text))
                    close()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isNotBlank()) trySend(SpeechEvent.PartialTranscript(text))
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            sr.startListening(intent)
        }

        awaitClose {
            mainHandler.post {
                recognizer?.apply {
                    stopListening()
                    destroy()
                }
                recognizer = null
            }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            recognizer?.cancel()
        }
    }

    private fun errorMessage(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Client side error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Missing microphone permission"
        SpeechRecognizer.ERROR_NETWORK -> "Network error"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — please try again"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
        SpeechRecognizer.ERROR_SERVER -> "Server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
        else -> "Unknown speech recognition error ($errorCode)"
    }
}
