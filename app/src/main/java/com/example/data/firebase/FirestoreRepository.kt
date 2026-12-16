package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.AhxanCatalog
import com.example.data.model.AiModelConfig
import com.example.data.model.AiToolConfig
import com.example.data.model.ApiRequestLog
import com.example.data.model.AppConfig
import com.example.data.model.AppNotification
import com.example.data.model.AuditLog
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.DeveloperApiKey
import com.example.data.model.SubscriptionOrder
import com.example.data.model.SubscriptionPlan
import com.example.data.model.ToolRun
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

data class GeneratedApiKeyResult(
    val keyId: String,
    val rawKey: String,
    val prefix: String
)

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userRef(uid: String) = db.collection("users").document(uid)

    suspend fun ensureUserProfileExists(): Result<Unit> {
        val current = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = current.uid
        val path = "users/$uid"
        return try {
            val snap = userRef(uid).get().await()
            if (!snap.exists()) {
                val displayName = current.displayName?.takeIf { it.isNotBlank() }?.take(80)
                    ?: current.email?.substringBefore('@')?.take(80)
                    ?: "AhxanAI Explorer"
                val email = current.email?.takeIf { it.isNotBlank() } ?: "$uid@ahxanai.local"
                val photoUrl = current.photoUrl?.toString()?.take(600) ?: ""
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "planId" to "free",
                    "creditsBalance" to 100L,
                    "monthlyCreditsLimit" to 100L,
                    "apiRequestsUsed" to 0L,
                    "apiRequestsLimit" to 100L,
                    "videoGenerationsUsed" to 0L,
                    "videoGenerationsLimit" to 5L,
                    "role" to "user",
                    "suspended" to false,
                    "preferredTheme" to "dark",
                    "preferredModelId" to "gemini-4-hydrogen",
                    "ttsVoiceRate" to 1.0,
                    "ttsVoicePitch" to 1.0,
                    "lastCreditResetAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                userRef(uid).set(payload).await()

                // Create welcome notification
                val notifId = "welcome_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                userRef(uid).collection("notifications").document(notifId).set(
                    mapOf(
                        "userId" to uid,
                        "title" to "Welcome to AhxanAI Lab",
                        "body" to "Your Free workspace is ready with 100 monthly AI credits and 1 Developer API key slot.",
                        "category" to "welcome",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun seedDefaultCatalogIfAdmin(): Result<Unit> {
        val user = auth.currentUser ?: return Result.success(Unit)
        val isBootstrapAdmin = user.isEmailVerified && user.email == "ahxantalib@gmail.com"
        val adminDocExists = runCatching {
            db.collection("admins").document(user.uid).get().await().exists()
        }.getOrDefault(false)
        if (!isBootstrapAdmin && !adminDocExists) return Result.success(Unit)

        return try {
            val plansExist = db.collection("plans").limit(1).get().await().isEmpty.not()
            if (!plansExist) {
                AhxanCatalog.defaultPlans.forEach { p ->
                    db.collection("plans").document(p.id).set(
                        mapOf(
                            "name" to p.name,
                            "priceInr" to p.priceInr,
                            "creditsPerMonth" to p.creditsPerMonth,
                            "apiRequestsPerMonth" to p.apiRequestsPerMonth,
                            "videoLimitPerMonth" to p.effectiveVideoLimit(),
                            "maxApiKeys" to p.maxApiKeys,
                            "modelsLabel" to p.modelsLabel,
                            "customPricing" to p.customPricing,
                            "enabled" to p.enabled,
                            "sortOrder" to p.sortOrder,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            val modelsExist = db.collection("ai_models").limit(1).get().await().isEmpty.not()
            if (!modelsExist) {
                AhxanCatalog.defaultModels.forEach { m ->
                    db.collection("ai_models").document(m.id).set(
                        mapOf(
                            "providerName" to m.providerName,
                            "modelId" to m.modelId,
                            "displayName" to m.displayName,
                            "category" to m.category,
                            "creditCost" to m.creditCost,
                            "rateLimitRpm" to m.rateLimitRpm,
                            "enabled" to m.enabled,
                            "defaultModel" to m.defaultModel,
                            "fallbackModelId" to m.fallbackModelId,
                            "supportsVision" to m.supportsVision,
                            "supportsImageGen" to m.supportsImageGen,
                            "description" to m.description,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            val toolsExist = db.collection("ai_tools_config").limit(1).get().await().isEmpty.not()
            if (!toolsExist) {
                AhxanCatalog.tools.forEach { t ->
                    db.collection("ai_tools_config").document(t.toolId).set(
                        mapOf(
                            "toolId" to t.toolId,
                            "name" to t.name,
                            "enabled" to true,
                            "creditCost" to t.defaultCreditCost,
                            "assignedModelId" to t.defaultModelId,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            val configDoc = db.collection("app_config").document("settings").get().await()
            if (!configDoc.exists()) {
                val cfg = AppConfig()
                db.collection("app_config").document("settings").set(
                    mapOf(
                        "maintenanceMode" to cfg.maintenanceMode,
                        "maintenanceMessage" to cfg.maintenanceMessage,
                        "bannerTitle" to cfg.bannerTitle,
                        "bannerSubtitle" to cfg.bannerSubtitle,
                        "bannerEnabled" to cfg.bannerEnabled,
                        "announcementText" to cfg.announcementText,
                        "faqsSummary" to cfg.faqsSummary,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "catalog_seed")
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            userRef(userId)
                .snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateProfilePreferences(
        displayName: String,
        preferredTheme: String,
        preferredModelId: String,
        ttsVoiceRate: Double,
        ttsVoicePitch: Double
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val cleanName = displayName.trim().ifBlank { "AhxanAI User" }.take(80)
            val safeRate = ttsVoiceRate.coerceIn(0.5, 2.0)
            val safePitch = ttsVoicePitch.coerceIn(0.5, 2.0)
            userRef(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "preferredTheme" to preferredTheme,
                    "preferredModelId" to preferredModelId,
                    "ttsVoiceRate" to safeRate,
                    "ttsVoicePitch" to safePitch,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun hasEnoughCredits(cost: Long): Result<Boolean> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val safeCost = cost.coerceIn(0L, 50L)
            val snap = userRef(uid).get().await()
            val current = snap.getLong("creditsBalance") ?: 0L
            if (current < safeCost) {
                Result.failure(IllegalStateException("Insufficient credits ($current remaining, $safeCost required). Upgrade plan to continue."))
            } else {
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun consumeCredits(cost: Long): Result<Long> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val safeCost = cost.coerceIn(0L, 50L)
            val remaining = db.runTransaction { tx ->
                val snap = tx.get(userRef(uid))
                val current = snap.getLong("creditsBalance") ?: 0L
                if (current < safeCost) {
                    throw IllegalStateException("Insufficient credits ($current remaining, $safeCost required). Upgrade plan to continue.")
                }
                val updated = current - safeCost
                tx.update(
                    userRef(uid),
                    mapOf(
                        "creditsBalance" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                updated
            }.await()

            if (remaining in 1L..15L) {
                val notifId = "low_credits_${System.currentTimeMillis()}"
                userRef(uid).collection("notifications").document(notifId).set(
                    mapOf(
                        "userId" to uid,
                        "title" to "Low Credits Alert",
                        "body" to "You have $remaining credits left. Upgrade your plan to avoid interruptions.",
                        "category" to "credits",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(remaining)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val path = "users/$userId/conversations"
        emitAll(
            userRef(userId).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        val path = "users/$userId/conversations/$conversationId/messages"
        emitAll(
            userRef(userId).collection("conversations").document(conversationId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun createConversation(title: String, modelId: String): Result<String> {
        val uid = requireUserId()
        val id = "conv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$uid/conversations/$id"
        return try {
            userRef(uid).collection("conversations").document(id).set(
                mapOf(
                    "userId" to uid,
                    "title" to title.trim().ifBlank { "New Chat" }.take(120),
                    "modelId" to modelId,
                    "lastMessagePreview" to "",
                    "messageCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameConversation(conversationId: String, newTitle: String): Result<Unit> {
        val uid = requireUserId()
        val path = "users/$uid/conversations/$conversationId"
        return try {
            val clean = newTitle.trim().ifBlank { "Untitled Chat" }.take(120)
            userRef(uid).collection("conversations").document(conversationId).update(
                mapOf("title" to clean, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        val uid = requireUserId()
        val path = "users/$uid/conversations/$conversationId"
        return try {
            val convRef = userRef(uid).collection("conversations").document(conversationId)
            val msgs = convRef.collection("messages").get().await()
            val batch = db.batch()
            msgs.documents.forEach { batch.delete(it.reference) }
            batch.delete(convRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun appendMessage(
        conversationId: String,
        role: String,
        text: String,
        modelId: String,
        creditsUsed: Long,
        hasAttachment: Boolean,
        newTitleIfFirst: String? = null
    ): Result<String> {
        val uid = requireUserId()
        val msgId = "msg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val convRef = userRef(uid).collection("conversations").document(conversationId)
        val msgRef = convRef.collection("messages").document(msgId)
        return try {
            val safeText = text.take(40000).ifBlank { "(empty)" }
            msgRef.set(
                mapOf(
                    "userId" to uid,
                    "conversationId" to conversationId,
                    "role" to role,
                    "text" to safeText,
                    "modelId" to modelId,
                    "creditsUsed" to creditsUsed.coerceIn(0L, 500L),
                    "hasAttachment" to hasAttachment,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val updatePayload = mutableMapOf<String, Any>(
                "lastMessagePreview" to safeText.take(280),
                "messageCount" to FieldValue.increment(1),
                "modelId" to modelId,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!newTitleIfFirst.isNullOrBlank()) {
                updatePayload["title"] = newTitleIfFirst.trim().take(120)
            }
            convRef.update(updatePayload).await()
            Result.success(msgId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(conversationId: String, messageId: String): Result<Unit> {
        val uid = requireUserId()
        val msgRef = userRef(uid).collection("conversations").document(conversationId)
            .collection("messages").document(messageId)
        return try {
            msgRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordToolRun(
        toolId: String,
        toolName: String,
        promptPreview: String,
        outputPreview: String,
        modelId: String,
        creditsUsed: Long
    ): Result<Unit> {
        val uid = requireUserId()
        val runId = "run_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$uid/tool_runs/$runId"
        return try {
            userRef(uid).collection("tool_runs").document(runId).set(
                mapOf(
                    "userId" to uid,
                    "toolId" to toolId.take(64),
                    "toolName" to toolName.take(80),
                    "promptPreview" to promptPreview.take(450),
                    "outputPreview" to outputPreview.take(1800),
                    "modelId" to modelId.take(80),
                    "creditsUsed" to creditsUsed.coerceIn(0L, 500L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeApiKeys(userId: String): Flow<List<DeveloperApiKey>> = flow {
        val path = "users/$userId/api_keys"
        emitAll(
            userRef(userId).collection("api_keys")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(DeveloperApiKey::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun createDeveloperApiKey(name: String, maxKeysAllowed: Long): Result<GeneratedApiKeyResult> {
        val uid = requireUserId()
        val keyId = "key_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$uid/api_keys/$keyId"
        return try {
            val existing = userRef(uid).collection("api_keys").get().await()
            val activeCount = existing.documents.count { it.getBoolean("revoked") != true }
            if (activeCount >= maxKeysAllowed) {
                return Result.failure(
                    IllegalStateException("Plan limit reached ($activeCount/$maxKeysAllowed active API keys). Revoke an old key or upgrade plan.")
                )
            }

            val randomBytes = ByteArray(24)
            SecureRandom().nextBytes(randomBytes)
            val hexToken = randomBytes.joinToString("") { "%02x".format(it) }
            val rawKey = "ax_live_$hexToken"
            val keyPrefix = rawKey.take(14) + "..."
            val sha256 = MessageDigest.getInstance("SHA-256")
                .digest(rawKey.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

            userRef(uid).collection("api_keys").document(keyId).set(
                mapOf(
                    "userId" to uid,
                    "name" to name.trim().ifBlank { "Production Key" }.take(64),
                    "keyPrefix" to keyPrefix,
                    "keyHash" to sha256,
                    "revoked" to false,
                    "requestsCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(GeneratedApiKeyResult(keyId = keyId, rawKey = rawKey, prefix = keyPrefix))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeApiKey(userId: String, keyId: String, revoke: Boolean = true): Result<Unit> {
        val path = "users/$userId/api_keys/$keyId"
        return try {
            userRef(userId).collection("api_keys").document(keyId).update(
                mapOf("revoked" to revoke, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeApiLogs(userId: String): Flow<List<ApiRequestLog>> = flow {
        val path = "users/$userId/api_logs"
        emitAll(
            userRef(userId).collection("api_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snap -> snap.toObjects(ApiRequestLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeOrders(userId: String): Flow<List<SubscriptionOrder>> = flow {
        val path = "users/$userId/orders"
        emitAll(
            userRef(userId).collection("orders")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(SubscriptionOrder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeNotifications(userId: String): Flow<List<AppNotification>> = flow {
        val path = "users/$userId/notifications"
        emitAll(
            userRef(userId).collection("notifications")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snap -> snap.toObjects(AppNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    if (error is CancellationException && error.cause == null) throw error
                    if (auth.currentUser?.uid == userId) handleFirestoreError(error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun markNotificationRead(userId: String, notifId: String): Result<Unit> {
        val path = "users/$userId/notifications/$notifId"
        return try {
            userRef(userId).collection("notifications").document(notifId).update("read", true).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observePlans(): Flow<List<SubscriptionPlan>> =
        db.collection("plans")
            .orderBy("sortOrder", Query.Direction.ASCENDING)
            .snapshots()
            .map { snap ->
                val list = snap.toObjects(SubscriptionPlan::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                list.ifEmpty { AhxanCatalog.defaultPlans }
            }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "plans")
                emit(AhxanCatalog.defaultPlans)
            }

    fun observeModels(): Flow<List<AiModelConfig>> =
        db.collection("ai_models")
            .snapshots()
            .map { snap ->
                val list = snap.toObjects(AiModelConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                list.ifEmpty { AhxanCatalog.defaultModels }
            }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "ai_models")
                emit(AhxanCatalog.defaultModels)
            }

    fun observeToolsConfig(): Flow<List<AiToolConfig>> =
        db.collection("ai_tools_config")
            .snapshots()
            .map { snap ->
                val list = snap.toObjects(AiToolConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (list.isEmpty()) {
                    AhxanCatalog.tools.map {
                        AiToolConfig(it.toolId, it.toolId, it.name, true, it.defaultCreditCost, it.defaultModelId)
                    }
                } else list
            }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "ai_tools_config")
                emit(emptyList())
            }

    fun observeAppConfig(): Flow<AppConfig> =
        db.collection("app_config").document("settings")
            .snapshots()
            .map { snap ->
                snap.toObject(AppConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: AppConfig()
            }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.GET, "app_config/settings")
                emit(AppConfig())
            }

    // ==================== ADMIN OPERATIONS ====================
    suspend fun checkIsAdmin(uid: String): Boolean {
        val current = auth.currentUser
        if (current != null && current.isEmailVerified && current.email == "ahxantalib@gmail.com") {
            return true
        }
        return runCatching {
            db.collection("admins").document(uid).get().await().exists()
        }.getOrDefault(false)
    }

    fun observeAllUsersForAdmin(): Flow<List<UserProfile>> =
        db.collection("users").snapshots()
            .map { it.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "users")
                throw error
            }

    fun observeAllOrdersForAdmin(): Flow<List<SubscriptionOrder>> =
        db.collectionGroup("orders").snapshots()
            .map { snap ->
                snap.toObjects(SubscriptionOrder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "orders_group")
                emit(emptyList())
            }

    fun observeAllApiKeysForAdmin(): Flow<List<DeveloperApiKey>> =
        db.collectionGroup("api_keys").snapshots()
            .map { snap -> snap.toObjects(DeveloperApiKey::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "api_keys_group")
                emit(emptyList())
            }

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        db.collection("audit_logs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap -> snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                if (error is CancellationException && error.cause == null) throw error
                handleFirestoreError(error, OperationType.LIST, "audit_logs")
                emit(emptyList())
            }

    private suspend fun writeAuditLog(action: String, targetType: String, targetId: String, details: String) {
        val user = auth.currentUser ?: return
        val logId = "audit_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        db.collection("audit_logs").document(logId).set(
            mapOf(
                "adminUid" to user.uid,
                "adminEmail" to (user.email ?: ""),
                "action" to action.take(80),
                "targetType" to targetType.take(40),
                "targetId" to targetId.take(128),
                "details" to details.take(500),
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun adminUpdateUserStatus(
        targetUid: String,
        suspended: Boolean,
        role: String,
        creditsBalance: Long
    ): Result<Unit> = try {
        userRef(targetUid).update(
            mapOf(
                "suspended" to suspended,
                "role" to role,
                "creditsBalance" to creditsBalance.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        writeAuditLog("USER_UPDATED", "user", targetUid, "suspended=$suspended, role=$role, credits=$creditsBalance")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "users/$targetUid")
        Result.failure(e)
    }

    suspend fun adminSaveModel(model: AiModelConfig): Result<Unit> = try {
        val docId = model.id.ifBlank { model.modelId }.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        db.collection("ai_models").document(docId).set(
            mapOf(
                "providerName" to model.providerName.take(60),
                "modelId" to model.modelId.take(80),
                "displayName" to model.displayName.take(80),
                "category" to model.category.take(40),
                "creditCost" to model.creditCost.coerceIn(0L, 500L),
                "rateLimitRpm" to model.rateLimitRpm.coerceIn(1L, 10000L),
                "enabled" to model.enabled,
                "defaultModel" to model.defaultModel,
                "fallbackModelId" to model.fallbackModelId.take(80),
                "supportsVision" to model.supportsVision,
                "supportsImageGen" to model.supportsImageGen,
                "description" to model.description.take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        writeAuditLog("MODEL_SAVED", "ai_model", docId, "enabled=${model.enabled}, cost=${model.creditCost}")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "ai_models/${model.id}")
        Result.failure(e)
    }

    suspend fun adminToggleTool(toolId: String, name: String, enabled: Boolean, creditCost: Long, modelId: String): Result<Unit> = try {
        db.collection("ai_tools_config").document(toolId).set(
            mapOf(
                "toolId" to toolId,
                "name" to name.take(80),
                "enabled" to enabled,
                "creditCost" to creditCost.coerceIn(0L, 500L),
                "assignedModelId" to modelId.take(80),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        writeAuditLog("TOOL_UPDATED", "ai_tool", toolId, "enabled=$enabled, cost=$creditCost")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "ai_tools_config/$toolId")
        Result.failure(e)
    }

    suspend fun adminSavePlan(plan: SubscriptionPlan): Result<Unit> = try {
        val docId = plan.id.ifBlank { plan.name.lowercase().replace(Regex("[^a-z0-9_\\-]"), "_") }
        db.collection("plans").document(docId).set(
            mapOf(
                "name" to plan.name.take(40),
                "priceInr" to plan.priceInr.coerceIn(0L, 1000000L),
                "creditsPerMonth" to plan.creditsPerMonth.coerceIn(0L, 10000000L),
                "apiRequestsPerMonth" to plan.apiRequestsPerMonth.coerceIn(0L, 10000000L),
                "videoLimitPerMonth" to plan.effectiveVideoLimit().coerceIn(0L, 1000000L),
                "maxApiKeys" to plan.maxApiKeys.coerceIn(0L, 500L),
                "modelsLabel" to plan.modelsLabel.take(120),
                "customPricing" to plan.customPricing,
                "enabled" to plan.enabled,
                "sortOrder" to plan.sortOrder.coerceIn(0L, 100L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        writeAuditLog("PLAN_SAVED", "plan", docId, "price=₹${plan.priceInr}, credits=${plan.creditsPerMonth}, enabled=${plan.enabled}")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "plans/${plan.id}")
        Result.failure(e)
    }

    suspend fun adminSaveAppConfig(config: AppConfig): Result<Unit> = try {
        db.collection("app_config").document("settings").set(
            mapOf(
                "maintenanceMode" to config.maintenanceMode,
                "maintenanceMessage" to config.maintenanceMessage.take(400),
                "bannerTitle" to config.bannerTitle.take(120),
                "bannerSubtitle" to config.bannerSubtitle.take(240),
                "bannerEnabled" to config.bannerEnabled,
                "announcementText" to config.announcementText.take(1000),
                "faqsSummary" to config.faqsSummary.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        writeAuditLog("APP_CONFIG_UPDATED", "app_config", "settings", "maintenance=${config.maintenanceMode}, banner=${config.bannerEnabled}")
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "app_config/settings")
        Result.failure(e)
    }

    suspend fun deleteCurrentAccount(): Result<Unit> {
        val current = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = current.uid
        return try {
            userRef(uid).delete().await()
            current.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }
}
