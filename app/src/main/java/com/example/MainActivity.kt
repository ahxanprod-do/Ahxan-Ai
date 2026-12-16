package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.PreferencesStore
import com.example.core.configureAppCheck
import com.example.data.ai.AiLogicRepository
import com.example.data.firebase.FirestoreRepository
import com.example.data.model.AhxanCatalog
import com.example.data.model.AiToolSpec
import com.example.data.network.BackendClient
import com.example.ui.components.AuroraBackground
import com.example.ui.components.GlassCard
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.AiToolsHubScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DeveloperScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PlansAndPayzapiScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SplashScreenOverlay
import com.example.ui.screens.VoiceAssistantScreen
import com.example.ui.screens.signOutUser
import com.example.ui.theme.AhxanAILabTheme
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.RoseError
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.DeveloperBillingViewModel
import com.example.ui.viewmodel.MainSessionViewModel
import com.example.ui.viewmodel.SessionUiState
import com.example.ui.viewmodel.ToolsViewModel
import com.example.ui.viewmodel.VoiceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

private enum class MainTab(val label: String, val icon: ImageVector, val tag: String) {
    HOME("Home", Icons.Rounded.Home, "nav_home"),
    TOOLS("AI Tools", Icons.Rounded.AutoAwesome, "nav_tools"),
    CHAT("Chat", Icons.AutoMirrored.Rounded.Chat, "nav_chat"),
    DEVELOPER("Developers", Icons.Rounded.Code, "nav_developers"),
    PROFILE("Profile", Icons.Rounded.Person, "nav_profile")
}

private enum class OverlayRoute {
    NONE,
    VOICE_ASSISTANT,
    PLANS_PAYZAPI,
    ADMIN_CONSOLE
}

private fun authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val auth = Firebase.auth
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    auth.addAuthStateListener(listener)
    trySend(auth.currentUser)
    awaitClose { auth.removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // MUST run before any Firebase AI Logic / Firestore / Auth ViewModel calls.
        configureAppCheck(this, intent)

        setContent {
            val context = LocalContext.current
            val prefsStore = remember { PreferencesStore(context.applicationContext) }
            val onboardingDone by prefsStore.onboardingDone.collectAsStateWithLifecycle(initialValue = true)
            val themeMode by prefsStore.themeMode.collectAsStateWithLifecycle(initialValue = "dark")
            val currentUser by remember { authStateFlow() }.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
            val scope = rememberCoroutineScope()

            var showSplash by remember { mutableStateOf(true) }
            var forceShowOnboarding by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                delay(750L)
                showSplash = false
            }

            val darkTheme = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
                onDispose {}
            }

            AhxanAILabTheme(darkTheme = darkTheme) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        !onboardingDone || forceShowOnboarding -> {
                            OnboardingScreen(
                                onFinish = {
                                    forceShowOnboarding = false
                                    scope.launch { prefsStore.setOnboardingDone(true) }
                                }
                            )
                        }
                        currentUser == null -> {
                            AuthScreen(
                                onAuthSuccess = { /* authStateFlow updates automatically */ },
                                onReplayOnboarding = { forceShowOnboarding = true }
                            )
                        }
                        else -> {
                            val uid = currentUser!!.uid
                            key(uid) {
                                AuthenticatedWorkspace(
                                    uid = uid,
                                    prefsStore = prefsStore,
                                    darkTheme = darkTheme,
                                    themeMode = themeMode
                                )
                            }
                        }
                    }

                    SplashScreenOverlay(visible = showSplash)
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedWorkspace(
    uid: String,
    prefsStore: PreferencesStore,
    darkTheme: Boolean,
    themeMode: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val firestoreDb = remember(uid) {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }
    val firestoreRepo = remember(uid) { FirestoreRepository(firestoreDb, Firebase.auth) }
    val backendClient = remember { BackendClient() }
    val aiRepo = remember(uid) { AiLogicRepository(backendClient = backendClient, firebaseAuth = Firebase.auth) }

    val sessionVm: MainSessionViewModel = viewModel(
        key = "session_$uid",
        factory = MainSessionViewModel.provideFactory(firestoreRepo, prefsStore, uid)
    )
    val chatVm: ChatViewModel = viewModel(
        key = "chat_$uid",
        factory = ChatViewModel.provideFactory(firestoreRepo, aiRepo, uid)
    )
    val toolsVm: ToolsViewModel = viewModel(
        key = "tools_$uid",
        factory = ToolsViewModel.provideFactory(firestoreRepo, aiRepo)
    )
    val voiceVm: VoiceViewModel = viewModel(
        key = "voice_$uid",
        factory = VoiceViewModel.provideFactory(firestoreRepo, aiRepo)
    )
    val billingVm: DeveloperBillingViewModel = viewModel(
        key = "billing_$uid",
        factory = DeveloperBillingViewModel.provideFactory(firestoreRepo, backendClient, uid)
    )
    val adminVm: AdminViewModel = viewModel(
        key = "admin_$uid",
        factory = AdminViewModel.provideFactory(firestoreRepo, backendClient)
    )

    val userProfileState by sessionVm.userProfileState.collectAsStateWithLifecycle()
    val conversations by sessionVm.conversations.collectAsStateWithLifecycle()
    val models by sessionVm.models.collectAsStateWithLifecycle()
    val toolsConfig by sessionVm.toolsConfig.collectAsStateWithLifecycle()
    val appConfig by sessionVm.appConfig.collectAsStateWithLifecycle()
    val notifications by sessionVm.notifications.collectAsStateWithLifecycle()
    val isAdmin by sessionVm.isAdmin.collectAsStateWithLifecycle()
    val backendUrl by sessionVm.backendUrl.collectAsStateWithLifecycle()
    val statusBanner by sessionVm.statusBanner.collectAsStateWithLifecycle()

    LaunchedEffect(backendUrl) {
        aiRepo.backendBaseUrl = backendUrl
        backendClient.prewarm(backendUrl)
    }

    val apiKeys by billingVm.apiKeys.collectAsStateWithLifecycle()
    val orders by billingVm.orders.collectAsStateWithLifecycle()
    val plans by billingVm.plans.collectAsStateWithLifecycle()
    val activeCheckout by billingVm.activeCheckout.collectAsStateWithLifecycle()
    val healthState by billingVm.healthState.collectAsStateWithLifecycle()
    val isBillingBusy by billingVm.isBusy.collectAsStateWithLifecycle()
    val billingFeedback by billingVm.feedback.collectAsStateWithLifecycle()

    val userProfile = (userProfileState as? SessionUiState.Success)?.data
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember(uid) { mutableStateOf(MainTab.HOME) }
    var overlayRoute by remember(uid) { mutableStateOf(OverlayRoute.NONE) }
    var selectedTool by remember(uid) { mutableStateOf<AiToolSpec?>(null) }
    var pendingChatPrompt by remember(uid) { mutableStateOf<String?>(null) }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            sessionVm.clearBanner()
        }
    }

    LaunchedEffect(userProfile?.ttsVoiceRate, userProfile?.ttsVoicePitch) {
        if (userProfile != null) {
            voiceVm.setVoiceSettings(
                rate = userProfile.ttsVoiceRate.toFloat(),
                pitch = userProfile.ttsVoicePitch.toFloat()
            )
        }
    }

    // Account Suspended Guard
    if (userProfile?.suspended == true) {
        AuroraBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlassCard(
                    borderHighlight = true,
                    modifier = Modifier.widthIn(max = 460.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ReportProblem,
                        contentDescription = "Account suspended",
                        tint = RoseError,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Account Suspended", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Your AhxanAI Lab workspace is currently suspended. Contact ahxantalib@gmail.com for assistance.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = { signOutUser(credentialManager, scope) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Sign Out")
                    }
                }
            }
        }
        return
    }

    // Maintenance Mode Guard (non-admin)
    if (appConfig.maintenanceMode && !isAdmin) {
        AuroraBackground {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlassCard(
                    borderHighlight = true,
                    modifier = Modifier.widthIn(max = 460.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Build,
                        contentDescription = "Scheduled maintenance",
                        tint = AmberWarning,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Scheduled Maintenance", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = appConfig.maintenanceMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = { signOutUser(credentialManager, scope) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Sign Out")
                    }
                }
            }
        }
        return
    }

    // Back press closes active overlay or returns to Home tab
    if (overlayRoute == OverlayRoute.NONE && activeTab != MainTab.HOME && selectedTool == null) {
        BackHandler { activeTab = MainTab.HOME }
    }

    AuroraBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 840.dp

            val mainContent: @Composable () -> Unit = {
                when (overlayRoute) {
                    OverlayRoute.VOICE_ASSISTANT -> {
                        BackHandler { overlayRoute = OverlayRoute.NONE }
                        VoiceAssistantScreen(
                            viewModel = voiceVm,
                            preferredModelId = userProfile?.preferredModelId ?: "gemini-4-hydrogen",
                            creditsBalance = userProfile?.creditsBalance ?: 0L,
                            onBack = { overlayRoute = OverlayRoute.NONE }
                        )
                    }
                    OverlayRoute.PLANS_PAYZAPI -> {
                        PlansAndPayzapiScreen(
                            userProfile = userProfile,
                            plans = plans,
                            orders = orders,
                            activeCheckout = activeCheckout,
                            healthState = healthState,
                            backendUrl = backendUrl,
                            isBusy = isBillingBusy,
                            feedback = billingFeedback,
                            onClearFeedback = { billingVm.clearFeedback() },
                            onCheckHealth = { billingVm.checkBackendHealth(backendUrl) },
                            onSaveBackendUrl = { url -> sessionVm.setBackendUrl(url) },
                            onStartCheckout = { planId, provider ->
                                billingVm.startPayzapiCheckout(backendUrl, planId, provider)
                            },
                            onCheckStatus = { orderId ->
                                billingVm.checkOrderStatus(backendUrl, orderId)
                            },
                            onVerifyUtr = { orderId, utr ->
                                billingVm.verifyOrderUtr(backendUrl, orderId, utr)
                            },
                            onBack = { overlayRoute = OverlayRoute.NONE }
                        )
                    }
                    OverlayRoute.ADMIN_CONSOLE -> {
                        AdminScreen(
                            viewModel = adminVm,
                            isAdmin = isAdmin,
                            models = models,
                            toolsConfig = toolsConfig,
                            plans = plans,
                            appConfig = appConfig,
                            backendUrl = backendUrl,
                            onBack = { overlayRoute = OverlayRoute.NONE }
                        )
                    }
                    OverlayRoute.NONE -> {
                        when (activeTab) {
                            MainTab.HOME -> {
                                HomeScreen(
                                    userProfile = userProfile,
                                    appConfig = appConfig,
                                    models = models,
                                    conversations = conversations,
                                    notifications = notifications,
                                    isAdmin = isAdmin,
                                    isDarkTheme = darkTheme,
                                    onToggleTheme = {
                                        sessionVm.setThemeMode(if (darkTheme) "light" else "dark")
                                    },
                                    onQuickPromptSubmit = { prompt ->
                                        chatVm.startNewConversation()
                                        pendingChatPrompt = prompt
                                        activeTab = MainTab.CHAT
                                    },
                                    onOpenChat = { convId ->
                                        if (convId != null) chatVm.selectConversation(convId)
                                        else chatVm.startNewConversation()
                                        activeTab = MainTab.CHAT
                                    },
                                    onOpenVoice = {
                                        overlayRoute = OverlayRoute.VOICE_ASSISTANT
                                    },
                                    onOpenTool = { tool ->
                                        if (tool.toolId == "ai_chatbot") {
                                            activeTab = MainTab.CHAT
                                        } else {
                                            selectedTool = tool
                                            activeTab = MainTab.TOOLS
                                        }
                                    },
                                    onOpenDeveloper = {
                                        activeTab = MainTab.DEVELOPER
                                    },
                                    onOpenPlans = {
                                        overlayRoute = OverlayRoute.PLANS_PAYZAPI
                                    },
                                    onOpenAdmin = {
                                        overlayRoute = OverlayRoute.ADMIN_CONSOLE
                                    },
                                    onMarkNotificationRead = { notifId ->
                                        sessionVm.markNotificationRead(notifId)
                                    }
                                )
                            }
                            MainTab.TOOLS -> {
                                AiToolsHubScreen(
                                    toolsViewModel = toolsVm,
                                    toolsConfig = toolsConfig,
                                    models = models,
                                    creditsBalance = userProfile?.creditsBalance ?: 0L,
                                    videoUsed = userProfile?.videoGenerationsUsed ?: 0L,
                                    videoLimit = userProfile?.videoGenerationsLimit
                                        ?: AhxanCatalog.defaultVideoLimitForPlan(userProfile?.planId ?: "free"),
                                    selectedTool = selectedTool,
                                    onSelectTool = { selectedTool = it },
                                    onOpenChatbot = { activeTab = MainTab.CHAT }
                                )
                            }
                            MainTab.CHAT -> {
                                ChatScreen(
                                    viewModel = chatVm,
                                    models = models,
                                    creditsBalance = userProfile?.creditsBalance ?: 0L,
                                    isDarkTheme = darkTheme,
                                    onToggleTheme = {
                                        sessionVm.setThemeMode(if (darkTheme) "light" else "dark")
                                    },
                                    initialPrompt = pendingChatPrompt,
                                    onInitialPromptConsumed = { pendingChatPrompt = null }
                                )
                            }
                            MainTab.DEVELOPER -> {
                                DeveloperScreen(
                                    viewModel = billingVm,
                                    userProfile = userProfile,
                                    models = models,
                                    backendUrl = backendUrl,
                                    onSaveBackendUrl = { url -> sessionVm.setBackendUrl(url) },
                                    onOpenPlans = { overlayRoute = OverlayRoute.PLANS_PAYZAPI }
                                )
                            }
                            MainTab.PROFILE -> {
                                ProfileScreen(
                                    userProfile = userProfile,
                                    isAdmin = isAdmin,
                                    themeMode = themeMode,
                                    backendUrl = backendUrl,
                                    models = models,
                                    apiKeysCount = apiKeys.count { !it.revoked },
                                    conversationsCount = conversations.size,
                                    orders = orders,
                                    isCheckingOrder = isBillingBusy,
                                    billingFeedback = billingFeedback,
                                    onClearBillingFeedback = { billingVm.clearFeedback() },
                                    onSavePreferences = { name, theme, modelId, rate, pitch ->
                                        sessionVm.updateProfile(name, theme, modelId, rate, pitch)
                                    },
                                    onThemeModeChange = { mode ->
                                        sessionVm.setThemeMode(mode)
                                    },
                                    onSaveBackendUrl = { url ->
                                        sessionVm.setBackendUrl(url)
                                    },
                                    onOpenPlans = {
                                        overlayRoute = OverlayRoute.PLANS_PAYZAPI
                                    },
                                    onCheckOrderStatus = { orderId ->
                                        billingVm.checkOrderStatus(backendUrl, orderId)
                                    },
                                    onOpenAdmin = {
                                        overlayRoute = OverlayRoute.ADMIN_CONSOLE
                                    },
                                    onSignOut = {
                                        signOutUser(credentialManager, scope)
                                    },
                                    onDeleteAccount = {
                                        sessionVm.deleteAccount {
                                            signOutUser(credentialManager, scope)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (useNavRail) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbarHostState) }
                ) { padding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        if (overlayRoute == OverlayRoute.NONE) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Spacer(Modifier.height(12.dp))
                                MainTab.entries.forEach { tab ->
                                    NavigationRailItem(
                                        selected = activeTab == tab,
                                        onClick = {
                                            selectedTool = null
                                            activeTab = tab
                                        },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .imePadding()
                        ) {
                            mainContent()
                        }
                    }
                }
            } else {
                val density = LocalDensity.current
                val imeBottomPx = WindowInsets.ime.getBottom(density)
                val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
                val isKeyboardOpen = imeBottomPx > navBarBottomPx + with(density) { 24.dp.roundToPx() }

                Scaffold(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (overlayRoute == OverlayRoute.NONE && !isKeyboardOpen) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                            ) {
                                MainTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = activeTab == tab,
                                        onClick = {
                                            selectedTool = null
                                            activeTab = tab
                                        },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        modifier = Modifier.testTag(tab.tag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            .imePadding()
                    ) {
                        mainContent()
                    }
                }
            }
        }
    }
}
