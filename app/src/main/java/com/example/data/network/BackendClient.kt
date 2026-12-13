package com.example.data.network

import kotlinx.coroutines.Dispatchers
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
    val amountInr: Long,
    val provider: String,
    val status: String
)

data class PayzapiCheckResponse(
    val orderId: String,
    val payzapiOrderId: String,
    val status: String,
    val amountInr: Long,
    val planId: String
)

data class ApiPlaygroundResult(
    val statusCode: Int,
    val body: String,
    val latencyMs: Long
)

class BackendClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun createPayzapiOrder(
        baseUrl: String,
        firebaseIdToken: String,
        planId: String,
        provider: String
    ): Result<PayzapiCreateResponse> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("planId", planId)
                put("provider", provider)
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/payments/create")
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
                    orderId = json?.getString("orderId").orEmpty(),
                    payzapiOrderId = json?.getString("payzapiOrderId").orEmpty(),
                    checkoutUrl = json?.getString("checkoutUrl").orEmpty(),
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
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/payments/check?order_id=$orderId")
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
                        planId = json?.optString("planId").orEmpty()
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
                .url("${baseUrl.trimEnd('/')}$endpointPath")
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
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/admin/monthly-reset")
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
}
