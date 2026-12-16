package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.core.AppCheckState
import com.example.data.network.BackendClient
import com.example.data.network.BackendVideoResult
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
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream

private const val TAG = "AiLogicRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L
private const val BACKEND_AI_TIMEOUT_MS = 90_000L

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

class AiLogicRepository(
    private val backendClient: BackendClient? = null,
    private val firebaseAuth: FirebaseAuth? = null
) {
    @Volatile
    var backendBaseUrl: String = "https://ahxanai-backend.onrender.com"

    companion object {
        @Volatile
        private var appCheckRejectedOnDevice: Boolean = false
    }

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

    private fun isAppCheckFailure(t: Throwable): Boolean {
        return generateSequence(t) { it.cause }.any { err ->
            val msg = err.message.orEmpty().lowercase()
            "app check" in msg || "appcheck" in msg || "attestation" in msg
        }
    }

    private fun canUseBackendFallback(): Boolean =
        backendClient != null && firebaseAuth?.currentUser != null

    private fun shouldPreferBackendDirectly(): Boolean =
        canUseBackendFallback() && (appCheckRejectedOnDevice || (BuildConfig.DEBUG && !AppCheckState.hasIntentDebugToken))

    private fun mapModelForBackend(modelId: String, preferFast: Boolean = false): String {
        if (preferFast) return "gemini-2.5-flash-lite"
        return when (modelId) {
            "gemini-3.5-flash-lite" -> "gemini-2.5-flash-lite"
            "gemini-4-argon" -> "gemini-2.5-pro"
            "gemini-4-hydrogen", "gemini-3.8-flash", "gemini-nano-banana-2.1" -> "gemini-2.5-flash"
            else -> modelId
        }
    }

    private fun encodeBitmapToJpegBase64(bitmap: Bitmap?): String? {
        if (bitmap == null) return null
        val softwareBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        } ?: return null

        val maxSide = maxOf(softwareBitmap.width, softwareBitmap.height)
        val scaled = if (maxSide > 1024) {
            val scale = 1024f / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                softwareBitmap,
                (softwareBitmap.width * scale).toInt().coerceAtLeast(1),
                (softwareBitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            softwareBitmap
        }
        val stream = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun getFirebaseIdTokenOrThrow(): String {
        val user = firebaseAuth?.currentUser
            ?: throw IllegalStateException("Please sign in with Google to use AI.")
        return user.getIdToken(false).await().token
            ?: throw IllegalStateException("Could not obtain Firebase auth token.")
    }

    private fun streamBackendTextFallback(
        modelId: String,
        systemPrompt: String,
        historyPairs: List<Pair<String, String>>,
        prompt: String,
        attachedBitmap: Bitmap?,
        preferFast: Boolean = false
    ): Flow<String> = flow {
        val client = backendClient
            ?: throw IllegalStateException("Backend client unavailable.")
        val token = getFirebaseIdTokenOrThrow()
        val imgB64 = encodeBitmapToJpegBase64(attachedBitmap)
        val mappedModel = mapModelForBackend(modelId, preferFast = preferFast)
        withTimeout(BACKEND_AI_TIMEOUT_MS) {
            client.streamAppAiReply(
                baseUrl = backendBaseUrl,
                firebaseIdToken = token,
                modelId = mappedModel,
                systemInstruction = systemPrompt,
                historyPairs = historyPairs,
                prompt = prompt,
                imageBase64 = imgB64,
                imageMimeType = "image/jpeg"
            ).collect { partial ->
                emit(partial)
            }
        }
    }

    private suspend fun callBackendTextFallback(
        modelId: String,
        systemPrompt: String,
        historyPairs: List<Pair<String, String>>,
        prompt: String,
        attachedBitmap: Bitmap?,
        preferFast: Boolean = false
    ): String {
        val client = backendClient
            ?: throw IllegalStateException("Backend client unavailable.")
        val token = getFirebaseIdTokenOrThrow()
        val imgB64 = encodeBitmapToJpegBase64(attachedBitmap)
        val mappedModel = mapModelForBackend(modelId, preferFast = preferFast)
        return withTimeout(BACKEND_AI_TIMEOUT_MS) {
            client.generateAppAiReply(
                baseUrl = backendBaseUrl,
                firebaseIdToken = token,
                modelId = mappedModel,
                systemInstruction = systemPrompt,
                historyPairs = historyPairs,
                prompt = prompt,
                imageBase64 = imgB64,
                imageMimeType = "image/jpeg"
            ).getOrThrow()
        }
    }

    private suspend fun callBackendImageFallback(
        prompt: String,
        referenceBitmap: Bitmap?
    ): Bitmap {
        val client = backendClient
            ?: throw IllegalStateException("Backend client unavailable.")
        val token = getFirebaseIdTokenOrThrow()
        val refB64 = encodeBitmapToJpegBase64(referenceBitmap)
        val bytes = withTimeout(BACKEND_AI_TIMEOUT_MS) {
            client.generateAppAiImage(
                baseUrl = backendBaseUrl,
                firebaseIdToken = token,
                prompt = prompt,
                imageBase64 = refB64,
                imageMimeType = "image/jpeg"
            ).getOrThrow()
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("Failed to decode generated image.")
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
        val cleanMsg = userMessage.ifBlank { "Analyze the attached image." }
        if (shouldPreferBackendDirectly()) {
            streamBackendTextFallback(
                modelId = modelId,
                systemPrompt = systemPrompt,
                historyPairs = historyPairs,
                prompt = cleanMsg,
                attachedBitmap = attachedBitmap
            ).collect { emit(it) }
            return@flow
        }

        val historyContent = normalizeChatHistory(historyPairs)
        val turnContent = content(role = "user") {
            if (attachedBitmap != null) image(attachedBitmap)
            if (userMessage.isNotBlank()) text(userMessage)
        }

        val accumulated = StringBuilder()
        try {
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
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (canUseBackendFallback() && accumulated.isEmpty()) {
                if (isAppCheckFailure(e)) appCheckRejectedOnDevice = true
                Log.w(TAG, "Client AI chat fallback to streaming backend", e)
                streamBackendTextFallback(
                    modelId = modelId,
                    systemPrompt = systemPrompt,
                    historyPairs = historyPairs,
                    prompt = cleanMsg,
                    attachedBitmap = attachedBitmap
                ).collect { emit(it) }
            } else {
                throw e
            }
        }
    }

    fun streamToolExecution(
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        attachedBitmap: Bitmap? = null
    ): Flow<String> = flow {
        if (shouldPreferBackendDirectly()) {
            streamBackendTextFallback(
                modelId = modelId,
                systemPrompt = systemPrompt,
                historyPairs = emptyList(),
                prompt = userPrompt,
                attachedBitmap = attachedBitmap
            ).collect { emit(it) }
            return@flow
        }

        val promptContent = content {
            if (attachedBitmap != null) image(attachedBitmap)
            text(userPrompt)
        }
        val accumulated = StringBuilder()
        try {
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
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (canUseBackendFallback() && accumulated.isEmpty()) {
                if (isAppCheckFailure(e)) appCheckRejectedOnDevice = true
                Log.w(TAG, "Client AI tool fallback to streaming backend", e)
                streamBackendTextFallback(
                    modelId = modelId,
                    systemPrompt = systemPrompt,
                    historyPairs = emptyList(),
                    prompt = userPrompt,
                    attachedBitmap = attachedBitmap
                ).collect { emit(it) }
            } else {
                throw e
            }
        }
    }

    suspend fun generateVoiceResponse(
        modelId: String,
        transcriptHistory: List<Pair<String, String>>,
        spokenText: String
    ): String {
        val sys = "You are AhxanAI Voice Assistant. Respond conversationally, clearly, and concisely in plain spoken prose without markdown symbols or asterisks so text-to-speech reads naturally."
        if (shouldPreferBackendDirectly()) {
            return callBackendTextFallback(
                modelId = modelId,
                systemPrompt = sys,
                historyPairs = transcriptHistory,
                prompt = spokenText,
                attachedBitmap = null,
                preferFast = true
            ).trim()
        }

        val historyContent = normalizeChatHistory(transcriptHistory)
        return try {
            val response = runWithFallback(modelId, sys) { model ->
                val chat = model.startChat(history = historyContent)
                chat.sendMessage(spokenText)
            }
            response.text?.trim().orEmpty()
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (canUseBackendFallback()) {
                if (isAppCheckFailure(e)) appCheckRejectedOnDevice = true
                Log.w(TAG, "Routing voice query via authenticated backend", e)
                callBackendTextFallback(
                    modelId = modelId,
                    systemPrompt = sys,
                    historyPairs = transcriptHistory,
                    prompt = spokenText,
                    attachedBitmap = null,
                    preferFast = true
                ).trim()
            } else {
                throw e
            }
        }
    }

    suspend fun generateImage(prompt: String, referenceBitmap: Bitmap? = null): Bitmap {
        if (canUseBackendFallback()) {
            return callBackendImageFallback(prompt, referenceBitmap)
        }

        return try {
            withTimeout(IMAGE_TIMEOUT_MS) {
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
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            if (canUseBackendFallback()) {
                if (isAppCheckFailure(e)) appCheckRejectedOnDevice = true
                callBackendImageFallback(prompt, referenceBitmap)
            } else {
                throw e
            }
        }
    }

    suspend fun generateVideo(prompt: String, referenceBitmap: Bitmap? = null): BackendVideoResult {
        val client = backendClient
            ?: throw IllegalStateException("Backend client unavailable.")
        val token = getFirebaseIdTokenOrThrow()
        val refB64 = encodeBitmapToJpegBase64(referenceBitmap)
        return withTimeout(155_000L) {
            client.generateAppAiVideo(
                baseUrl = backendBaseUrl,
                firebaseIdToken = token,
                prompt = prompt,
                imageBase64 = refB64,
                imageMimeType = "image/jpeg"
            ).getOrThrow()
        }
    }
}
