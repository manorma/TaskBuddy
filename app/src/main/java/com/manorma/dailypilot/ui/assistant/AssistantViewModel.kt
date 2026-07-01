package com.manorma.dailypilot.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.manorma.dailypilot.orchestrator.AssistantOrchestrator
import com.manorma.dailypilot.speech.SpeechEvent
import com.manorma.dailypilot.speech.SpeechRecognitionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class Speaker { USER, ASSISTANT }

data class ConversationEntry(val speaker: Speaker, val text: String)

data class AssistantUiState(
    val isListening: Boolean = false,
    val isProcessing: Boolean = false,
    val partialTranscript: String = "",
    val conversationLog: List<ConversationEntry> = emptyList(),
    val errorMessage: String? = null,
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val speechRecognitionManager: SpeechRecognitionManager,
    private val assistantOrchestrator: AssistantOrchestrator,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AssistantUiState())
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private var listenJob: Job? = null

    val isSpeechAvailable: Boolean get() = speechRecognitionManager.isRecognitionAvailable

    fun startListening() {
        if (_uiState.value.isListening) return
        listenJob = viewModelScope.launch {
            _uiState.update { it.copy(isListening = true, partialTranscript = "", errorMessage = null) }
            speechRecognitionManager.listen().collect { event ->
                when (event) {
                    is SpeechEvent.PartialTranscript ->
                        _uiState.update { it.copy(partialTranscript = event.text) }

                    is SpeechEvent.FinalTranscript -> {
                        _uiState.update { it.copy(isListening = false, partialTranscript = "") }
                        if (event.text.isNotBlank()) submitUserText(event.text)
                    }

                    is SpeechEvent.Error ->
                        _uiState.update { it.copy(isListening = false, partialTranscript = "", errorMessage = event.message) }

                    else -> Unit
                }
            }
        }
    }

    fun stopListening() {
        listenJob?.cancel()
        speechRecognitionManager.cancelListening()
        _uiState.update { it.copy(isListening = false) }
    }

    fun submitTypedText(text: String) {
        if (text.isNotBlank()) submitUserText(text)
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearConversation() {
        assistantOrchestrator.resetConversation()
        _uiState.update { it.copy(conversationLog = emptyList()) }
    }

    private fun submitUserText(text: String) {
        _uiState.update {
            it.copy(
                conversationLog = it.conversationLog + ConversationEntry(Speaker.USER, text),
                isProcessing = true,
            )
        }
        viewModelScope.launch {
            runCatching { assistantOrchestrator.handleUserUtterance(text) }
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            conversationLog = it.conversationLog + ConversationEntry(Speaker.ASSISTANT, result.responseText),
                            isProcessing = false,
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(isProcessing = false, errorMessage = error.message ?: "Something went wrong") }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        listenJob?.cancel()
    }
}
