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
import com.example.data.model.AiToolSpec
import com.example.data.model.ToolMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ToolExecutionState {
    data object Idle : ToolExecutionState
    data object Loading : ToolExecutionState
    data class Streaming(val text: String) : ToolExecutionState
    data class TextSuccess(val text: String) : ToolExecutionState
    data class ImageSuccess(val bitmap: Bitmap, val prompt: String) : ToolExecutionState
    data class VideoSuccess(
        val videoBytes: ByteArray,
        val prompt: String,
        val model: String,
        val videoUsed: Long,
        val videoLimit: Long
    ) : ToolExecutionState
    data class Error(val message: String) : ToolExecutionState
}

class ToolsViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: AiLogicRepository
) : ViewModel() {

    private val _executionState = MutableStateFlow<ToolExecutionState>(ToolExecutionState.Idle)
    val executionState: StateFlow<ToolExecutionState> = _executionState.asStateFlow()

    fun resetOutput() {
        _executionState.value = ToolExecutionState.Idle
    }

    fun runTool(
        tool: AiToolSpec,
        prompt: String,
        modelId: String,
        creditCost: Long,
        attachedBitmap: Bitmap? = null
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank() && attachedBitmap == null) {
            _executionState.value = ToolExecutionState.Error("Please enter an input prompt or attach an image.")
            return
        }

        viewModelScope.launch {
            _executionState.value = ToolExecutionState.Loading
            try {
                val creditCheck = firestoreRepo.hasEnoughCredits(creditCost)
                if (creditCheck.isFailure) {
                    _executionState.value = ToolExecutionState.Error(
                        creditCheck.exceptionOrNull()?.localizedMessage ?: "Insufficient credits."
                    )
                    return@launch
                }

                if (tool.mode == ToolMode.IMAGE_GEN) {
                    val bitmap = aiRepo.generateImage(cleanPrompt, attachedBitmap)
                    val deductRes = firestoreRepo.consumeCredits(creditCost)
                    if (deductRes.isFailure) {
                        _executionState.value = ToolExecutionState.Error(
                            deductRes.exceptionOrNull()?.localizedMessage ?: "Credit verification failed."
                        )
                        return@launch
                    }
                    _executionState.value = ToolExecutionState.ImageSuccess(bitmap, cleanPrompt)
                    firestoreRepo.recordToolRun(
                        toolId = tool.toolId,
                        toolName = tool.name,
                        promptPreview = cleanPrompt,
                        outputPreview = "[Generated Image 1024x1024]",
                        modelId = "hf/FLUX.1-schnell",
                        creditsUsed = creditCost
                    )
                } else if (tool.mode == ToolMode.VIDEO_GEN) {
                    val videoRes = aiRepo.generateVideo(cleanPrompt, attachedBitmap)
                    _executionState.value = ToolExecutionState.VideoSuccess(
                        videoBytes = videoRes.videoBytes,
                        prompt = cleanPrompt.ifBlank { "[Image-to-Video]" },
                        model = videoRes.model,
                        videoUsed = videoRes.videoUsed,
                        videoLimit = videoRes.videoLimit
                    )
                    firestoreRepo.recordToolRun(
                        toolId = tool.toolId,
                        toolName = tool.name,
                        promptPreview = cleanPrompt.ifBlank { "[Image-to-Video]" },
                        outputPreview = "[Generated AI Video MP4 (${videoRes.videoUsed}/${videoRes.videoLimit})]",
                        modelId = videoRes.model,
                        creditsUsed = creditCost
                    )
                } else {
                    var finalOutput = ""
                    aiRepo.streamToolExecution(
                        modelId = modelId,
                        systemPrompt = tool.systemPrompt,
                        userPrompt = cleanPrompt.ifBlank { "Analyze the attached image carefully." },
                        attachedBitmap = attachedBitmap
                    ).collect { partial ->
                        finalOutput = partial
                        _executionState.value = ToolExecutionState.Streaming(partial)
                    }

                    if (finalOutput.isBlank()) {
                        _executionState.value = ToolExecutionState.Error("Model returned an empty response.")
                    } else {
                        val deductRes = firestoreRepo.consumeCredits(creditCost)
                        if (deductRes.isFailure) {
                            _executionState.value = ToolExecutionState.Error(
                                deductRes.exceptionOrNull()?.localizedMessage ?: "Credit verification failed."
                            )
                            return@launch
                        }
                        _executionState.value = ToolExecutionState.TextSuccess(finalOutput)
                        firestoreRepo.recordToolRun(
                            toolId = tool.toolId,
                            toolName = tool.name,
                            promptPreview = cleanPrompt.ifBlank { "[Image input]" },
                            outputPreview = finalOutput,
                            modelId = modelId,
                            creditsUsed = creditCost
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("ToolsVM", "Tool ${tool.toolId} timed out", e)
                _executionState.value = ToolExecutionState.Error("Generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ToolsVM", "Tool ${tool.toolId} failed", e)
                _executionState.value = ToolExecutionState.Error(
                    e.localizedMessage ?: "Tool execution failed."
                )
            }
        }
    }

    companion object {
        fun provideFactory(
            firestoreRepo: FirestoreRepository,
            aiRepo: AiLogicRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { ToolsViewModel(firestoreRepo, aiRepo) }
        }
    }
}
