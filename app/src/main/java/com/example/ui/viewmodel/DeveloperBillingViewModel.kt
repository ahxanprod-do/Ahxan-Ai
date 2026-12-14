package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.FirestoreRepository
import com.example.data.firebase.GeneratedApiKeyResult
import com.example.data.model.ApiRequestLog
import com.example.data.model.DeveloperApiKey
import com.example.data.model.SubscriptionOrder
import com.example.data.model.SubscriptionPlan
import com.example.data.network.ApiPlaygroundResult
import com.example.data.network.BackendClient
import com.example.data.network.BackendHealthResponse
import com.example.data.network.PayzapiCreateResponse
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

sealed interface BackendHealthUiState {
    data object Unknown : BackendHealthUiState
    data object Checking : BackendHealthUiState
    data class Online(val health: BackendHealthResponse) : BackendHealthUiState
    data class Offline(val message: String) : BackendHealthUiState
}

class DeveloperBillingViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val backendClient: BackendClient,
    private val currentUserId: String
) : ViewModel() {

    val apiKeys: StateFlow<List<DeveloperApiKey>> =
        firestoreRepo.observeApiKeys(currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val apiLogs: StateFlow<List<ApiRequestLog>> =
        firestoreRepo.observeApiLogs(currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orders: StateFlow<List<SubscriptionOrder>> =
        firestoreRepo.observeOrders(currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val plans: StateFlow<List<SubscriptionPlan>> =
        firestoreRepo.observePlans()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _oneTimeGeneratedKey = MutableStateFlow<GeneratedApiKeyResult?>(null)
    val oneTimeGeneratedKey: StateFlow<GeneratedApiKeyResult?> = _oneTimeGeneratedKey.asStateFlow()

    private val _playgroundResult = MutableStateFlow<ApiPlaygroundResult?>(null)
    val playgroundResult: StateFlow<ApiPlaygroundResult?> = _playgroundResult.asStateFlow()

    private val _activeCheckout = MutableStateFlow<PayzapiCreateResponse?>(null)
    val activeCheckout: StateFlow<PayzapiCreateResponse?> = _activeCheckout.asStateFlow()

    private val _healthState = MutableStateFlow<BackendHealthUiState>(BackendHealthUiState.Unknown)
    val healthState: StateFlow<BackendHealthUiState> = _healthState.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    private var lastStatusCheckMs = 0L

    fun checkBackendHealth(backendUrl: String) {
        viewModelScope.launch {
            _healthState.value = BackendHealthUiState.Checking
            val res = backendClient.checkHealth(backendUrl)
            _healthState.value = if (res.isSuccess) {
                BackendHealthUiState.Online(res.getOrThrow())
            } else {
                BackendHealthUiState.Offline(
                    res.exceptionOrNull()?.localizedMessage ?: "Backend unreachable at $backendUrl"
                )
            }
        }
    }

    fun createApiKey(name: String, maxKeysAllowed: Long) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = firestoreRepo.createDeveloperApiKey(name, maxKeysAllowed)
            _isBusy.value = false
            if (res.isSuccess) {
                _oneTimeGeneratedKey.value = res.getOrThrow()
            } else {
                _feedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to create API key"
            }
        }
    }

    fun dismissOneTimeKey() {
        _oneTimeGeneratedKey.value = null
    }

    fun revokeApiKey(keyId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.revokeApiKey(currentUserId, keyId, true)
            _feedback.value = if (res.isSuccess) "API key revoked"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to revoke key"
        }
    }

    fun runPlayground(
        backendUrl: String,
        apiKey: String,
        endpoint: String,
        modelId: String,
        prompt: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _feedback.value = null
            val res = backendClient.callDeveloperApi(backendUrl, apiKey, endpoint, modelId, prompt)
            _isBusy.value = false
            if (res.isSuccess) {
                _playgroundResult.value = res.getOrThrow()
            } else {
                _feedback.value = "Backend unreachable at $backendUrl: ${res.exceptionOrNull()?.localizedMessage ?: "Connection failed"}"
            }
        }
    }

    fun startPayzapiCheckout(
        backendUrl: String,
        planId: String,
        provider: String,
        onCheckoutReady: (PayzapiCreateResponse) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _feedback.value = null
            try {
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: throw IllegalStateException("Please sign in again before checkout.")
                val res = backendClient.createPayzapiOrder(backendUrl, token, planId, provider)
                if (res.isSuccess) {
                    val created = res.getOrThrow()
                    _activeCheckout.value = created
                    onCheckoutReady(created)
                } else {
                    _feedback.value = res.exceptionOrNull()?.localizedMessage
                        ?: "PayZapi checkout unavailable. Verify backend URL & PAYZAPI_API_KEY."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedback.value = e.localizedMessage ?: "Checkout failed"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun checkOrderStatus(backendUrl: String, orderId: String) {
        val now = System.currentTimeMillis()
        if (now - lastStatusCheckMs < 4_000L) {
            _feedback.value = "Please wait a few seconds before checking status again."
            return
        }
        lastStatusCheckMs = now

        viewModelScope.launch {
            _isBusy.value = true
            _feedback.value = null
            try {
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: throw IllegalStateException("Session expired. Sign in again.")
                val res = backendClient.checkPayzapiStatus(backendUrl, token, orderId)
                if (res.isSuccess) {
                    val checked = res.getOrThrow()
                    _feedback.value = when (checked.status) {
                        "successful" -> "Payment verified! Subscription activated."
                        "pending" -> "Payment is still pending on PayZapi. Complete payment and check again."
                        "expired" -> "Order expired. Please initiate a new checkout."
                        else -> "Payment failed. No charges were applied."
                    }
                    if (checked.status == "successful") {
                        _activeCheckout.value = null
                    }
                } else {
                    _feedback.value = res.exceptionOrNull()?.localizedMessage ?: "Status verification failed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedback.value = e.localizedMessage ?: "Verification error"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun verifyOrderUtr(backendUrl: String, orderId: String, utr: String) {
        val cleanUtr = utr.trim()
        if (cleanUtr.length < 6) {
            _feedback.value = "Enter a valid 12-digit UPI UTR or transaction hash."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            _feedback.value = null
            try {
                val token = Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
                    ?: throw IllegalStateException("Session expired. Sign in again.")
                val res = backendClient.verifyPayzapiUtr(backendUrl, token, orderId, cleanUtr)
                if (res.isSuccess) {
                    val checked = res.getOrThrow()
                    if (checked.status == "successful") {
                        _feedback.value = "UTR verified! Subscription and credits are now active."
                        _activeCheckout.value = null
                    } else {
                        _feedback.value = checked.message.ifBlank {
                            "UTR submitted — payment still pending confirmation."
                        }
                    }
                } else {
                    _feedback.value = res.exceptionOrNull()?.localizedMessage ?: "UTR verification failed."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedback.value = e.localizedMessage ?: "UTR verification error"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }

    companion object {
        fun provideFactory(
            firestoreRepo: FirestoreRepository,
            backendClient: BackendClient,
            userId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { DeveloperBillingViewModel(firestoreRepo, backendClient, userId) }
        }
    }
}
