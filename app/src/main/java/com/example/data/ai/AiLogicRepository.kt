package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "AiLogicRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class AiLogicRepository {

    private fun buildTextModel(modelName: String, systemPrompt: String?): GenerativeModel {
        val level = when (modelName) {
            "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
            "gemini-4-hydrogen", "gemini-3.8-flash", "gemini-4-argon" -> ThinkingLevel.LOW
            else -> ThinkingLevel.LOW
        }
        val sysContent = systemPrompt?.takeIf { it.isNotBlank() }?.let {
            content { text(it) }
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sysContent
        )
    }

    private val imageModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primaryModelId: String,
        systemPrompt: String?,
        block: suspend (GenerativeModel) -> T
    ): T {
        val safePrimary = if (primaryModelId == "gemini-nano-banana-2.1") {
            "gemini-4-hydrogen"
        } else {
            primaryModelId
        }
        val primary = buildTextModel(safePrimary, systemPrompt)
        val fallback = buildTextModel("gemini-3.5-flash-lite", systemPrompt)

        if (safePrimary == "gemini-3.5-flash-lite") {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $safePrimary timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model $safePrimary hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun normalizeChatHistory(historyPairs: List<Pair<String, String>>): List<Content> {
        val merged = mutableListOf<Pair<String, StringBuilder>>()
        for ((rawRole, rawText) in historyPairs) {
            val trimmed = rawText.trim()
            if (trimmed.isBlank()) continue
            val role = if (rawRole == "model") "model" else "user"
            val last = merged.lastOrNull()
            if (last != null && last.first == role) {
                last.second.append("\n").append(trimmed)
            } else {
                merged.add(role to StringBuilder(trimmed))
            }
        }
        while (merged.isNotEmpty() && merged.first().first != "user") {
            merged.removeAt(0)
        }
        while (merged.isNotEmpty() && merged.last().first != "model") {
            merged.removeAt(merged.lastIndex)
        }
        return merged.map { (role, sb) ->
            content(role = role) { text(sb.toString()) }
        }
    }

    fun streamChatReply(
        modelId: String,
        historyPairs: List<Pair<String, String>>,
        userMessage: String,
        attachedBitmap: Bitmap? = null,
        systemPrompt: String = "You are AhxanAI Lab, a helpful, concise, high-precision AI assistant. Format code in Markdown fenced blocks."
    ): Flow<String> = flow {
        val historyContent = normalizeChatHistory(historyPairs)
        val turnContent = content(role = "user") {
            if (attachedBitmap != null) image(attachedBitmap)
            if (userMessage.isNotBlank()) text(userMessage)
        }

        val accumulated = StringBuilder()
        runWithFallback(modelId, systemPrompt) { model ->
            accumulated.clear()
            val chat = model.startChat(history = historyContent)
            chat.sendMessageStream(turnContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
    }

    fun streamToolExecution(
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        attachedBitmap: Bitmap? = null
    ): Flow<String> = flow {
        val promptContent = content {
            if (attachedBitmap != null) image(attachedBitmap)
            text(userPrompt)
        }
        val accumulated = StringBuilder()
        runWithFallback(modelId, systemPrompt) { model ->
            accumulated.clear()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }
    }

    suspend fun generateVoiceResponse(
        modelId: String,
        transcriptHistory: List<Pair<String, String>>,
        spokenText: String
    ): String {
        val historyContent = normalizeChatHistory(transcriptHistory)
        val sys = "You are AhxanAI Voice Assistant. Respond conversationally, clearly, and concisely in plain spoken prose without markdown symbols or asterisks so text-to-speech reads naturally."
        val response = runWithFallback(modelId, sys) { model ->
            val chat = model.startChat(history = historyContent)
            chat.sendMessage(spokenText)
        }
        return response.text?.trim().orEmpty()
    }

    suspend fun generateImage(prompt: String, referenceBitmap: Bitmap? = null): Bitmap {
        return withTimeout(IMAGE_TIMEOUT_MS) {
            val response = if (referenceBitmap != null) {
                imageModel.generateContent(
                    content {
                        image(referenceBitmap)
                        text(prompt)
                    }
                )
            } else {
                imageModel.generateContent(prompt)
            }
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image ?: throw IllegalStateException("No image was returned by the model.")
        }
    }
}
