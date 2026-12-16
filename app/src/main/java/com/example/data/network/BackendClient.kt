package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class PayzapiCreateResponse(
    val orderId: String,
    val payzapiOrderId: String,
    val checkoutUrl: String,
    val upiLink: String = "",
    val qrData: String = "",
    val payableAmount: Double = 0.0,
    val expiresAt: String = "",
    val amountInr: Long,
    val provider: String,
    val status: String
)

data class PayzapiCheckResponse(
    val orderId: String,
    val payzapiOrderId: String,
    val status: String,
    val amountInr: Long,
    val planId: String,
    val message: String = ""
)

data class BackendHealthResponse(
    val ok: Boolean,
    val service: String,
    val payzapiConfigured: Boolean,
    val upstreamAiConfigured: Boolean,
    val latencyMs: Long
)

data class ApiPlaygroundResult(
    val statusCode: Int,
    val body: String,
    val latencyMs: Long
)

data class BackendVideoResult(
    val videoBytes: ByteArray,
    val model: String,
    val videoUsed: Long,
    val videoLimit: Long,
    val creditsBalance: Long
)

class BackendClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            throw IllegalArgumentException("Backend URL is empty. Enter your Render/Cloud Run HTTPS URL.")
        }
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (trimmed.startsWith("localhost", ignoreCase = true) ||
            trimmed.startsWith("10.0.2.2") ||
            trimmed.startsWith("127.0.0.1")
        ) {
            "http://$trimmed"
        } else {
            "https://$trimmed"
        }
    }

    suspend fun checkHealth(baseUrl: String): Result<BackendHealthResponse> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val req = Request.Builder()
                .url("$cleanBase/health")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful || json == null) {
                    return@withContext Result.failure(
                        IllegalStateException("Health check HTTP ${res.code}")
                    )
                }
                Result.success(
                    BackendHealthResponse(
                        ok = json.optBoolean("ok", false),
                        service = json.optString("service", "ahxanai-lab-backend"),
                        payzapiConfigured = json.optBoolean("payzapiConfigured", false),
                        upstreamAiConfigured = json.optBoolean("upstreamAiConfigured", false),
                        latencyMs = System.currentTimeMillis() - started
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun prewarm(baseUrl: String) = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val req = Request.Builder().url("$cleanBase/health").get().build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun createPayzapiOrder(
        baseUrl: String,
        firebaseIdToken: String,
        planId: String,
        provider: String
    ): Result<PayzapiCreateResponse> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val payload = JSONObject().apply {
                put("planId", planId)
                put("provider", provider)
            }.toString()
            val req = Request.Builder()
                .url("$cleanBase/api/payments/create")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val msg = json?.optString("error")?.ifBlank { null } ?: "Backend HTTP ${res.code}"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val parsed = PayzapiCreateResponse(
                    orderId = json?.optString("orderId").orEmpty(),
                    payzapiOrderId = json?.optString("payzapiOrderId").orEmpty(),
                    checkoutUrl = json?.optString("checkoutUrl").orEmpty(),
                    upiLink = json?.optString("upiLink").orEmpty(),
                    qrData = json?.optString("qrData").orEmpty(),
                    payableAmount = json?.optDouble("payableAmount", 0.0) ?: 0.0,
                    expiresAt = json?.optString("expiresAt").orEmpty(),
                    amountInr = json?.optLong("amountInr", 0L) ?: 0L,
                    provider = json?.optString("provider", provider).orEmpty(),
                    status = json?.optString("status", "pending").orEmpty()
                )
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun checkPayzapiStatus(
        baseUrl: String,
        firebaseIdToken: String,
        orderId: String
    ): Result<PayzapiCheckResponse> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val req = Request.Builder()
                .url("$cleanBase/api/payments/check?order_id=$orderId")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val msg = json?.optString("error")?.ifBlank { null } ?: "Backend HTTP ${res.code}"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                Result.success(
                    PayzapiCheckResponse(
                        orderId = json?.optString("orderId", orderId).orEmpty(),
                        payzapiOrderId = json?.optString("payzapiOrderId").orEmpty(),
                        status = json?.optString("status", "pending").orEmpty(),
                        amountInr = json?.optLong("amountInr", 0L) ?: 0L,
                        planId = json?.optString("planId").orEmpty(),
                        message = json?.optString("message").orEmpty()
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyPayzapiUtr(
        baseUrl: String,
        firebaseIdToken: String,
        orderId: String,
        utr: String
    ): Result<PayzapiCheckResponse> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val payload = JSONObject().apply {
                put("orderId", orderId)
                put("utr", utr.trim())
            }.toString()
            val req = Request.Builder()
                .url("$cleanBase/api/payments/verify")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val msg = json?.optString("error")?.ifBlank { null } ?: "Backend HTTP ${res.code}"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                Result.success(
                    PayzapiCheckResponse(
                        orderId = json?.optString("orderId", orderId).orEmpty(),
                        payzapiOrderId = json?.optString("payzapiOrderId").orEmpty(),
                        status = json?.optString("status", "pending").orEmpty(),
                        amountInr = json?.optLong("amountInr", 0L) ?: 0L,
                        planId = json?.optString("planId").orEmpty(),
                        message = json?.optString("message").orEmpty()
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun callDeveloperApi(
        baseUrl: String,
        apiKey: String,
        endpointPath: String,
        modelId: String,
        prompt: String
    ): Result<ApiPlaygroundResult> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val bodyJson = when (endpointPath) {
                "/api/v1/chat/completions" -> JSONObject().apply {
                    put("model", modelId)
                    put("messages", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    }))
                }
                "/api/v1/images/generations" -> JSONObject().apply {
                    put("model", "gemini-nano-banana-2.1")
                    put("prompt", prompt)
                }
                "/api/v1/audio/speech" -> JSONObject().apply {
                    put("model", "gemini-3.1-flash-tts-preview")
                    put("input", prompt)
                }
                else -> JSONObject().apply {
                    put("model", modelId)
                    put("audio_base64", prompt)
                    put("mime_type", "audio/mp3")
                }
            }
            val req = Request.Builder()
                .url("$cleanBase$endpointPath")
                .addHeader("Authorization", "Bearer $apiKey")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                Result.success(
                    ApiPlaygroundResult(
                        statusCode = res.code,
                        body = raw,
                        latencyMs = System.currentTimeMillis() - started
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun triggerMonthlyReset(
        baseUrl: String,
        firebaseIdToken: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val req = Request.Builder()
                .url("$cleanBase/api/admin/monthly-reset")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val msg = json?.optString("error")?.ifBlank { null } ?: "Backend HTTP ${res.code}"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                Result.success(json?.optInt("resetCount", 0) ?: 0)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateAppAiReply(
        baseUrl: String,
        firebaseIdToken: String,
        modelId: String,
        systemInstruction: String,
        historyPairs: List<Pair<String, String>>,
        prompt: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val historyArray = JSONArray()
            historyPairs.forEach { (role, text) ->
                if (text.isNotBlank()) {
                    historyArray.put(JSONObject().apply {
                        put("role", role)
                        put("text", text)
                    })
                }
            }
            val payload = JSONObject().apply {
                put("model", modelId)
                put("systemInstruction", systemInstruction)
                put("history", historyArray)
                put("prompt", prompt)
                if (!imageBase64.isNullOrBlank()) {
                    put("imageBase64", imageBase64)
                    put("imageMimeType", imageMimeType)
                }
            }.toString()
            val req = Request.Builder()
                .url("$cleanBase/api/app/generate")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val parsedErr = json?.optString("error")?.ifBlank { null }
                    val msg = parsedErr ?: if (res.code == 404) {
                        "Backend AI endpoint (/api/app/generate) not deployed yet on $cleanBase. Push & redeploy Render backend."
                    } else {
                        "Backend AI HTTP ${res.code}"
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                Result.success(json?.optString("text").orEmpty())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateAppAiImage(
        baseUrl: String,
        firebaseIdToken: String,
        prompt: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val payload = JSONObject().apply {
                put("prompt", prompt)
                if (!imageBase64.isNullOrBlank()) {
                    put("imageBase64", imageBase64)
                    put("imageMimeType", imageMimeType)
                }
            }.toString()
            val req = Request.Builder()
                .url("$cleanBase/api/app/image")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val parsedErr = json?.optString("error")?.ifBlank { null }
                    val msg = parsedErr ?: if (res.code == 404) {
                        "Backend Image endpoint (/api/app/image) not deployed yet on $cleanBase. Push & redeploy Render backend."
                    } else {
                        "Backend Image HTTP ${res.code}"
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val b64 = json?.optString("b64_json").orEmpty()
                if (b64.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Backend returned empty image data."))
                }
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                Result.success(bytes)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun streamAppAiReply(
        baseUrl: String,
        firebaseIdToken: String,
        modelId: String,
        systemInstruction: String,
        historyPairs: List<Pair<String, String>>,
        prompt: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Flow<String> = flow {
        val cleanBase = normalizeBaseUrl(baseUrl)
        val historyArray = JSONArray()
        historyPairs.forEach { (role, text) ->
            if (text.isNotBlank()) {
                historyArray.put(JSONObject().apply {
                    put("role", role)
                    put("text", text)
                })
            }
        }
        val payload = JSONObject().apply {
            put("model", modelId)
            put("systemInstruction", systemInstruction)
            put("history", historyArray)
            put("prompt", prompt)
            if (!imageBase64.isNullOrBlank()) {
                put("imageBase64", imageBase64)
                put("imageMimeType", imageMimeType)
            }
        }.toString()

        val req = Request.Builder()
            .url("$cleanBase/api/app/generate/stream")
            .addHeader("Authorization", "Bearer $firebaseIdToken")
            .addHeader("Accept", "text/event-stream")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { res ->
            if (res.code == 404) {
                // Backward compatibility with older deployed backends without /stream
                val fullReply = generateAppAiReply(
                    baseUrl = baseUrl,
                    firebaseIdToken = firebaseIdToken,
                    modelId = modelId,
                    systemInstruction = systemInstruction,
                    historyPairs = historyPairs,
                    prompt = prompt,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType
                ).getOrThrow()
                if (fullReply.isNotBlank()) emit(fullReply)
                return@use
            }
            if (!res.isSuccessful) {
                val rawErr = res.body?.string().orEmpty()
                val jsonErr = runCatching { JSONObject(rawErr) }.getOrNull()
                val msg = jsonErr?.optString("error")?.ifBlank { null } ?: "Backend AI HTTP ${res.code}"
                throw IllegalStateException(msg)
            }

            val source = res.body?.source() ?: throw IllegalStateException("Empty stream body")
            val accumulated = StringBuilder()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val dataStr = line.removePrefix("data:").trim()
                if (dataStr.isBlank()) continue
                val obj = runCatching { JSONObject(dataStr) }.getOrNull() ?: continue
                val errMsg = obj.optString("error")
                if (errMsg.isNotBlank()) {
                    throw IllegalStateException(errMsg)
                }
                val delta = obj.optString("delta")
                if (delta.isNotEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
                if (obj.optBoolean("done", false)) break
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateAppAiVideo(
        baseUrl: String,
        firebaseIdToken: String,
        prompt: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<BackendVideoResult> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val payload = JSONObject().apply {
                put("prompt", prompt)
                if (!imageBase64.isNullOrBlank()) {
                    put("imageBase64", imageBase64)
                    put("imageMimeType", imageMimeType)
                }
            }.toString()
            val req = Request.Builder()
                .url("$cleanBase/api/app/video")
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            val videoClient = client.newBuilder()
                .readTimeout(150, TimeUnit.SECONDS)
                .build()
            videoClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!res.isSuccessful) {
                    val parsedErr = json?.optString("error")?.ifBlank { null }
                    val msg = parsedErr ?: if (res.code == 404) {
                        "Backend Video endpoint (/api/app/video) not deployed yet on $cleanBase. Push & redeploy Render backend."
                    } else {
                        "Backend Video HTTP ${res.code}"
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val b64 = json?.optString("b64_json").orEmpty()
                if (b64.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Backend returned empty video data."))
                }
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                Result.success(
                    BackendVideoResult(
                        videoBytes = bytes,
                        model = json?.optString("model", "hf/LTX-Video-Distilled").orEmpty(),
                        videoUsed = json?.optLong("video_used", 0L) ?: 0L,
                        videoLimit = json?.optLong("video_limit", 5L) ?: 5L,
                        creditsBalance = json?.optLong("credits_balance", 0L) ?: 0L
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
