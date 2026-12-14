package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AiLogicRepository
import com.example.data.firebase.FirestoreRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class VoiceStage {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

data class VoiceTurn(
    val id: Long,
    val speaker: String,
    val text: String
)

class VoiceViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: AiLogicRepository
) : ViewModel() {

    private val _stage = MutableStateFlow(VoiceStage.IDLE)
    val stage: StateFlow<VoiceStage> = _stage.asStateFlow()

    private val _turns = MutableStateFlow<List<VoiceTurn>>(emptyList())
    val turns: StateFlow<List<VoiceTurn>> = _turns.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _speechRate = MutableStateFlow(1.0f)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    private val _speechPitch = MutableStateFlow(1.0f)
    val speechPitch: StateFlow<Float> = _speechPitch.asStateFlow()

    private val _speechLanguage = MutableStateFlow("en-US")
    val speechLanguage: StateFlow<String> = _speechLanguage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun setStage(newStage: VoiceStage) {
        _stage.value = newStage
    }

    fun toggleMute() {
        _isMuted.value = !_isMuted.value
    }

    fun setVoiceSettings(rate: Float, pitch: Float) {
        _speechRate.value = rate.coerceIn(0.6f, 1.8f)
        _speechPitch.value = pitch.coerceIn(0.6f, 1.8f)
    }

    fun setSpeechLanguage(languageTag: String) {
        _speechLanguage.value = languageTag
    }

    fun reportError(message: String) {
        _errorMessage.value = message
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun clearHistory() {
        _turns.value = emptyList()
        _errorMessage.value = null
    }

    fun processSpokenQuery(
        spokenText: String,
        modelId: String = "gemini-4-hydrogen",
        onReplyReady: (String) -> Unit
    ) {
        val clean = spokenText.trim()
        if (clean.isBlank()) {
            _stage.value = VoiceStage.IDLE
            return
        }
        if (_stage.value == VoiceStage.THINKING) return

        viewModelScope.launch {
            _errorMessage.value = null
            _stage.value = VoiceStage.THINKING

            try {
                val creditCheck = firestoreRepo.hasEnoughCredits(2L)
                if (creditCheck.isFailure) {
                    _errorMessage.value = creditCheck.exceptionOrNull()?.localizedMessage
                        ?: "Insufficient credits"
                    _stage.value = VoiceStage.IDLE
                    return@launch
                }

                val historySnapshot = _turns.value
                    .dropLastWhile { it.speaker == "You" }
                    .takeLast(10)
                    .map { (if (it.speaker == "You") "user" else "model") to it.text }

                val userTurn = VoiceTurn(System.currentTimeMillis(), "You", clean)
                _turns.value = _turns.value + userTurn

                val reply = aiRepo.generateVoiceResponse(modelId, historySnapshot, clean)
                if (reply.isBlank()) {
                    _errorMessage.value = "Voice model returned an empty reply. Try again."
                    _stage.value = VoiceStage.IDLE
                    return@launch
                }

                val deductRes = firestoreRepo.consumeCredits(2L)
                if (deductRes.isFailure) {
                    _errorMessage.value = deductRes.exceptionOrNull()?.localizedMessage
                        ?: "Credit verification failed."
                    _stage.value = VoiceStage.IDLE
                    return@launch
                }

                _turns.value = _turns.value + VoiceTurn(System.currentTimeMillis() + 1, "AhxanAI", reply)
                onReplyReady(reply)
            } catch (e: TimeoutCancellationException) {
                Log.e("VoiceVM", "Voice AI timed out", e)
                _errorMessage.value = "Voice response timed out. Please try again."
                _stage.value = VoiceStage.IDLE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("VoiceVM", "Voice AI failed", e)
                _errorMessage.value = e.localizedMessage ?: "Voice processing failed."
                _stage.value = VoiceStage.IDLE
            }
        }
    }

    companion object {
        fun provideFactory(
            firestoreRepo: FirestoreRepository,
            aiRepo: AiLogicRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { VoiceViewModel(firestoreRepo, aiRepo) }
        }
    }
}
