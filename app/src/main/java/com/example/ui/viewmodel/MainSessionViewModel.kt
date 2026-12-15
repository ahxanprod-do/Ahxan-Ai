package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.PreferencesStore
import com.example.data.firebase.FirestoreRepository
import com.example.data.model.AiModelConfig
import com.example.data.model.AiToolConfig
import com.example.data.model.AppConfig
import com.example.data.model.AppNotification
import com.example.data.model.Conversation
import com.example.data.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SessionUiState<out T> {
    data object Loading : SessionUiState<Nothing>
    data class Success<T>(val data: T) : SessionUiState<T>
    data class Error(val message: String) : SessionUiState<Nothing>
}

class MainSessionViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val prefsStore: PreferencesStore,
    val currentUserId: String
) : ViewModel() {

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    val onboardingDone: StateFlow<Boolean> = prefsStore.onboardingDone
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), true)

    val themeMode: StateFlow<String> = prefsStore.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "dark")

    val backendUrl: StateFlow<String> = prefsStore.backendUrl
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), "https://ahxanai-backend.onrender.com")

    val userProfileState: StateFlow<SessionUiState<UserProfile?>> =
        firestoreRepo.observeUserProfile(currentUserId)
            .map<UserProfile?, SessionUiState<UserProfile?>> { SessionUiState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w("MainSessionVM", "Error observing user profile", root)
                emit(SessionUiState.Error(root.localizedMessage ?: "Failed to load profile"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SessionUiState.Loading)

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

    val models: StateFlow<List<AiModelConfig>> =
        firestoreRepo.observeModels()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val toolsConfig: StateFlow<List<AiToolConfig>> =
        firestoreRepo.observeToolsConfig()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val appConfig: StateFlow<AppConfig> =
        firestoreRepo.observeAppConfig()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppConfig())

    val notifications: StateFlow<List<AppNotification>> =
        firestoreRepo.observeNotifications(currentUserId)
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    init {
        viewModelScope.launch {
            firestoreRepo.ensureUserProfileExists()
            val admin = firestoreRepo.checkIsAdmin(currentUserId)
            _isAdmin.value = admin
            if (admin) {
                firestoreRepo.seedDefaultCatalogIfAdmin()
            }
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            prefsStore.setThemeMode(mode)
        }
    }

    fun setBackendUrl(url: String) {
        viewModelScope.launch {
            prefsStore.setBackendUrl(url)
            _statusBanner.value = "Backend URL updated"
        }
    }

    fun markOnboardingDone() {
        viewModelScope.launch {
            prefsStore.setOnboardingDone(true)
        }
    }

    fun updateProfile(
        displayName: String,
        preferredTheme: String,
        preferredModelId: String,
        ttsVoiceRate: Double,
        ttsVoicePitch: Double
    ) {
        viewModelScope.launch {
            prefsStore.setThemeMode(preferredTheme)
            val res = firestoreRepo.updateProfilePreferences(
                displayName = displayName,
                preferredTheme = preferredTheme,
                preferredModelId = preferredModelId,
                ttsVoiceRate = ttsVoiceRate,
                ttsVoicePitch = ttsVoicePitch
            )
            _statusBanner.value = if (res.isSuccess) "Profile preferences saved"
            else res.exceptionOrNull()?.localizedMessage ?: "Failed to update profile"
        }
    }

    fun markNotificationRead(notifId: String) {
        viewModelScope.launch {
            firestoreRepo.markNotificationRead(currentUserId, notifId)
        }
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val res = firestoreRepo.deleteCurrentAccount()
            if (res.isSuccess) {
                onDeleted()
            } else {
                _statusBanner.value = res.exceptionOrNull()?.localizedMessage
                    ?: "Re-authenticate recently to delete your account."
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    companion object {
        fun provideFactory(
            firestoreRepo: FirestoreRepository,
            prefsStore: PreferencesStore,
            userId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { MainSessionViewModel(firestoreRepo, prefsStore, userId) }
        }
    }
}
