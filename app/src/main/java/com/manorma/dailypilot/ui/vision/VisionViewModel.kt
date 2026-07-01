package com.manorma.dailypilot.ui.vision

import android.content.Context
import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.manorma.dailypilot.orchestrator.AssistantOrchestrator
import com.manorma.dailypilot.vision.CameraXController
import com.manorma.dailypilot.vision.ImageLabelingService
import com.manorma.dailypilot.vision.TextRecognitionService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VisionUiState(
    val isCameraReady: Boolean = false,
    val isCapturing: Boolean = false,
    val isProcessing: Boolean = false,
    val lastCapturedBitmap: Bitmap? = null,
    val extractedText: String = "",
    val resultMessage: String? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class VisionViewModel @Inject constructor(
    private val cameraXController: CameraXController,
    private val textRecognitionService: TextRecognitionService,
    private val imageLabelingService: ImageLabelingService,
    private val assistantOrchestrator: AssistantOrchestrator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VisionUiState())
    val uiState: StateFlow<VisionUiState> = _uiState.asStateFlow()

    fun bindCamera(context: Context, lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        viewModelScope.launch {
            runCatching { cameraXController.bindToLifecycle(context, lifecycleOwner, previewView) }
                .onSuccess { _uiState.update { it.copy(isCameraReady = true) } }
                .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message ?: "Couldn't start the camera") } }
        }
    }

    fun captureAndProcess() {
        if (_uiState.value.isCapturing || _uiState.value.isProcessing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCapturing = true, errorMessage = null, resultMessage = null) }
            try {
                val bitmap = cameraXController.capturePhoto()
                _uiState.update { it.copy(isCapturing = false, lastCapturedBitmap = bitmap, isProcessing = true) }

                val text = textRecognitionService.recognizeText(bitmap)
                val labels = runCatching { imageLabelingService.labelImage(bitmap) }.getOrDefault(emptyList())
                _uiState.update { it.copy(extractedText = text) }

                if (text.isBlank()) {
                    _uiState.update {
                        it.copy(isProcessing = false, resultMessage = "Didn't detect any text in that photo — try getting closer.")
                    }
                    return@launch
                }

                val result = assistantOrchestrator.handleVisionCapture(text, labels)
                _uiState.update { it.copy(isProcessing = false, resultMessage = result.responseText) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isCapturing = false, isProcessing = false, errorMessage = e.message ?: "Capture failed") }
            }
        }
    }

    fun dismissResult() {
        _uiState.update { it.copy(resultMessage = null, extractedText = "", lastCapturedBitmap = null, errorMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        cameraXController.unbind()
    }
}
