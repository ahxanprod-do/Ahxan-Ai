package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.AiLogicRepository
import com.example.data.firebase.FirestoreRepository
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: AiLogicRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _selectedModelId = MutableStateFlow("gemini-4-hydrogen")
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _streamingReply = MutableStateFlow<String?>(null)
    val streamingReply: StateFlow<String?> = _streamingReply.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    private var activeGenerationJob: Job? = null

    val conversations: StateFlow<List<Conversation>> =
        firestoreRepo.observeConversations(currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @Suppress("OPT_IN_USAGE")
    val messages: StateFlow<List<ChatMessage>> =
        _activeConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(emptyList())
            } else {
                firestoreRepo.observeMessages(currentUserId, convId)
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(emptyList())
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun selectConversation(conversationId: String?) {
        _activeConversationId.value = conversationId
        _errorMessage.value = null
    }

    fun selectModel(modelId: String) {
        _selectedModelId.value = modelId
    }

    fun setAttachedBitmap(bitmap: Bitmap?) {
        _attachedBitmap.value = bitmap
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun startNewConversation() {
        _activeConversationId.value = null
        _streamingReply.value = null
        _errorMessage.value = null
    }

    fun renameConversation(conversationId: String, title: String) {
        viewModelScope.launch {
            val res = firestoreRepo.renameConversation(conversationId, title)
            if (res.isFailure) {
                _errorMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Rename failed"
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                _activeConversationId.value = null
            }
            val res = firestoreRepo.deleteConversation(conversationId)
            if (res.isFailure) {
                _errorMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Delete failed"
            }
        }
    }

    fun sendMessage(prompt: String, creditCost: Long = 2L) {
        val cleanPrompt = prompt.trim()
        val image = _attachedBitmap.value
        if (cleanPrompt.isBlank() && image == null) return
        if (_isGenerating.value) return

        activeGenerationJob = viewModelScope.launch {
            _isGenerating.value = true
            _errorMessage.value = null
            _streamingReply.value = ""

            try {
                val creditRes = firestoreRepo.consumeCredits(creditCost)
                if (creditRes.isFailure) {
                    _errorMessage.value = creditRes.exceptionOrNull()?.localizedMessage
                        ?: "Insufficient credits"
                    _isGenerating.value = false
                    _streamingReply.value = null
                    return@launch
                }

                var convId = _activeConversationId.value
                val isFirst = convId == null
                if (convId == null) {
                    val title = cleanPrompt.take(48).ifBlank { "Image Analysis" }
                    val created = firestoreRepo.createConversation(title, _selectedModelId.value)
                    if (created.isFailure) {
                        _errorMessage.value = created.exceptionOrNull()?.localizedMessage
                            ?: "Could not start conversation"
                        _isGenerating.value = false
                        _streamingReply.value = null
                        return@launch
                    }
                    convId = created.getOrThrow()
                    _activeConversationId.value = convId
                }

                val historyPairs = messages.value.takeLast(12).map { it.role to it.text }
                firestoreRepo.appendMessage(
                    conversationId = convId,
                    role = "user",
                    text = cleanPrompt.ifBlank { "[Attached Image]" },
                    modelId = _selectedModelId.value,
                    creditsUsed = 0L,
                    hasAttachment = image != null,
                    newTitleIfFirst = if (isFirst) cleanPrompt.take(48) else null
                )
                _attachedBitmap.value = null

                var finalReply = ""
                aiRepo.streamChatReply(
                    modelId = _selectedModelId.value,
                    historyPairs = historyPairs,
                    userMessage = cleanPrompt.ifBlank { "Analyze the attached image." },
                    attachedBitmap = image
                ).collect { partial ->
                    finalReply = partial
                    _streamingReply.value = partial
                }

                if (finalReply.isBlank()) {
                    _errorMessage.value = "Model returned an empty response."
                } else {
                    firestoreRepo.appendMessage(
                        conversationId = convId,
                        role = "model",
                        text = finalReply,
                        modelId = _selectedModelId.value,
                        creditsUsed = creditCost,
                        hasAttachment = false
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("ChatVM", "Chat request timed out", e)
                _errorMessage.value = "AI response timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatVM", "Chat generation failed", e)
                _errorMessage.value = e.localizedMessage ?: "Failed to generate AI response."
            } finally {
                _streamingReply.value = null
                _isGenerating.value = false
            }
        }
    }

    fun regenerateLastResponse(creditCost: Long = 2L) {
        val currentMessages = messages.value
        val convId = _activeConversationId.value ?: return
        val lastUser = currentMessages.lastOrNull { it.role == "user" } ?: return
        val lastMsg = currentMessages.lastOrNull()
        viewModelScope.launch {
            if (lastMsg != null && lastMsg.role == "model") {
                firestoreRepo.deleteMessage(convId, lastMsg.id)
            }
            sendMessage(lastUser.text, creditCost)
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        _streamingReply.value = null
        _isGenerating.value = false
    }

    companion object {
        fun provideFactory(
            firestoreRepo: FirestoreRepository,
            aiRepo: AiLogicRepository,
            userId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChatViewModel(firestoreRepo, aiRepo, userId) }
        }
    }
}
