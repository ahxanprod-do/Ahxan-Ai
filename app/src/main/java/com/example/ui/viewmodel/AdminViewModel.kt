package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.FirestoreRepository
import com.example.data.model.AiModelConfig
import com.example.data.model.AppConfig
import com.example.data.model.AuditLog
import com.example.data.model.DeveloperApiKey
import com.example.data.model.SubscriptionOrder
import com.example.data.model.SubscriptionPlan
import com.example.data.model.UserProfile
import com.example.data.network.BackendClient
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AdminViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val backendClient: BackendClient
) : ViewModel() {

    val users: StateFlow<List<UserProfile>> =
        firestoreRepo.observeAllUsersForAdmin()
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allOrders: StateFlow<List<SubscriptionOrder>> =
        firestoreRepo.observeAllOrdersForAdmin()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allApiKeys: StateFlow<List<DeveloperApiKey>> =
        firestoreRepo.observeAllApiKeysForAdmin()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> =
        firestoreRepo.observeAuditLogs()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _adminMessage = MutableStateFlow<String?>(null)
    val adminMessage: StateFlow<String?> = _adminMessage.asStateFlow()

    fun updateUser(uid: String, suspended: Boolean, role: String, credits: Long) {
        viewModelScope.launch {
            val res = firestoreRepo.adminUpdateUserStatus(uid, suspended, role, credits)
            _adminMessage.value = if (res.isSuccess) "User updated & audited"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to update user"
        }
    }

    fun saveModel(model: AiModelConfig) {
        viewModelScope.launch {
            val res = firestoreRepo.adminSaveModel(model)
            _adminMessage.value = if (res.isSuccess) "Model ${model.displayName} saved"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to save model"
        }
    }

    fun toggleTool(toolId: String, name: String, enabled: Boolean, creditCost: Long, modelId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.adminToggleTool(toolId, name, enabled, creditCost, modelId)
            _adminMessage.value = if (res.isSuccess) "Tool '$name' updated"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to update tool"
        }
    }

    fun savePlan(plan: SubscriptionPlan) {
        viewModelScope.launch {
            val res = firestoreRepo.adminSavePlan(plan)
            _adminMessage.value = if (res.isSuccess) "Plan ${plan.name} saved"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to save plan"
        }
    }

    fun revokeUserApiKey(userId: String, keyId: String, revoke: Boolean) {
        viewModelScope.launch {
            val res = firestoreRepo.revokeApiKey(userId, keyId, revoke)
            _adminMessage.value = if (res.isSuccess) "API key status updated"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to update API key"
        }
    }

    fun saveAppConfig(config: AppConfig) {
        viewModelScope.launch {
            val res = firestoreRepo.adminSaveAppConfig(config)
            _adminMessage.value = if (res.isSuccess) "App configuration published"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to save config"
        }
    }

    fun triggerMonthlyReset(backendUrl: String) {
        viewModelScope.launch {
            try {
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: throw IllegalStateException("Not authenticated")
                val res = backendClient.triggerMonthlyReset(backendUrl, token)
                _adminMessage.value = if (res.isSuccess) {
                    "Monthly credits reset for ${res.getOrThrow()} users"
                } else {
                    res.exceptionOrNull()?.localizedMessage ?: "Backend reset failed"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _adminMessage.value = e.localizedMessage ?: "Reset failed"
            }
        }
    }

    fun clearMessage() {
        _adminMessage.value = null
    }

    companion object {
        fun provideFactory(
            firestoreRepo: FirestoreRepository,
            backendClient: BackendClient
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { AdminViewModel(firestoreRepo, backendClient) }
        }
    }
}
