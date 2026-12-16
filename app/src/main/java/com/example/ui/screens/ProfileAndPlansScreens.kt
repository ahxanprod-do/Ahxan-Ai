package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Payment
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.AhxanCatalog
import com.example.data.model.AiModelConfig
import com.example.data.model.SubscriptionOrder
import com.example.data.model.SubscriptionPlan
import com.example.data.model.UserProfile
import com.example.data.network.PayzapiCreateResponse
import com.example.ui.components.GlassBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.viewmodel.BackendHealthUiState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RoseError
import com.example.ui.theme.VioletAurora
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatDateLabel(millis: Long?): String {
    if (millis == null || millis <= 0L) return "Not scheduled"
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(millis))
}

@Composable
fun ProfileScreen(
    userProfile: UserProfile?,
    isAdmin: Boolean,
    themeMode: String,
    backendUrl: String,
    models: List<AiModelConfig>,
    apiKeysCount: Int,
    conversationsCount: Int,
    orders: List<SubscriptionOrder>,
    isCheckingOrder: Boolean,
    billingFeedback: String?,
    onClearBillingFeedback: () -> Unit,
    onSavePreferences: (
        displayName: String,
        preferredTheme: String,
        preferredModelId: String,
        ttsRate: Double,
        ttsPitch: Double
    ) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onSaveBackendUrl: (String) -> Unit,
    onOpenPlans: () -> Unit,
    onCheckOrderStatus: (String) -> Unit,
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val context = LocalContext.current
    var displayName by remember(userProfile?.displayName) {
        mutableStateOf(userProfile?.displayName ?: "AhxanAI Explorer")
    }
    var selectedTheme by remember(themeMode) { mutableStateOf(themeMode) }
    var selectedModel by remember(userProfile?.preferredModelId) {
        mutableStateOf(userProfile?.preferredModelId ?: "gemini-4-hydrogen")
    }
    var voiceRate by remember(userProfile?.ttsVoiceRate) {
        mutableFloatStateOf((userProfile?.ttsVoiceRate ?: 1.0).toFloat())
    }
    var voicePitch by remember(userProfile?.ttsVoicePitch) {
        mutableFloatStateOf((userProfile?.ttsVoicePitch ?: 1.0).toFloat())
    }
    var backendUrlInput by remember(backendUrl) { mutableStateOf(backendUrl) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val availableModels = remember(models) {
        models.filter { it.enabled && !it.supportsImageGen }
            .ifEmpty { AhxanCatalog.defaultModels.filter { !it.supportsImageGen } }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Account Overview Card
        item {
            GlassCard(
                borderHighlight = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val photo = userProfile?.photoUrl.orEmpty()
                    if (photo.isNotBlank()) {
                        AsyncImage(
                            model = photo,
                            contentDescription = "Google account avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(CyanPulse, VioletAurora))),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (userProfile?.displayName?.firstOrNull() ?: 'A').uppercase(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userProfile?.displayName ?: "AhxanAI Explorer",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = userProfile?.email ?: "Signed in with Google",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassBadge(label = (userProfile?.planId ?: "free").uppercase() + " PLAN")
                            if (isAdmin) {
                                GlassBadge(label = "ADMIN", color = EmeraldSuccess)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                val credits = userProfile?.creditsBalance ?: 0L
                val monthlyLimit = (userProfile?.monthlyCreditsLimit ?: 100L).coerceAtLeast(1L)
                val progress = (credits.toFloat() / monthlyLimit.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "AI Credits: $credits / $monthlyLimit",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (userProfile?.subscriptionExpiresAt != null) {
                            "Renews ${formatDateLabel(userProfile.subscriptionExpiresAt.toDate().time)}"
                        } else {
                            "Monthly Tier"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )

                Spacer(Modifier.height(14.dp))
                val videoLimit = userProfile?.videoGenerationsLimit
                    ?: AhxanCatalog.defaultVideoLimitForPlan(userProfile?.planId ?: "free")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProfileStatBox(
                            label = "AI Videos",
                            value = "${userProfile?.videoGenerationsUsed ?: 0}/$videoLimit",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatBox(
                            label = "API Calls",
                            value = "${userProfile?.apiRequestsUsed ?: 0}/${userProfile?.apiRequestsLimit ?: 100}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProfileStatBox(
                            label = "API Keys",
                            value = "$apiKeysCount",
                            modifier = Modifier.weight(1f)
                        )
                        ProfileStatBox(
                            label = "Chats",
                            value = "$conversationsCount",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GradientPrimaryButton(
                        text = "Plans & Billing",
                        icon = Icons.Rounded.WorkspacePremium,
                        onClick = onOpenPlans,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_upgrade_button")
                    )
                    if (isAdmin) {
                        OutlinedButton(
                            onClick = onOpenAdmin,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("profile_admin_button")
                        ) {
                            Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Admin Console")
                        }
                    }
                }
            }
        }

        // Editable Profile & AI Preferences
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Text(
                    text = "Workspace Preferences",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_display_name_input")
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Theme Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEach { (key, label) ->
                        FilterChip(
                            selected = selectedTheme == key,
                            onClick = {
                                selectedTheme = key
                                onThemeModeChange(key)
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("profile_theme_$key")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Preferred AI Model",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableModels, key = { it.modelId }) { model ->
                        FilterChip(
                            selected = selectedModel == model.modelId,
                            onClick = { selectedModel = model.modelId },
                            label = { Text(model.displayName) },
                            modifier = Modifier.testTag("profile_model_${model.modelId}")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Voice Speed: ${String.format(Locale.US, "%.2fx", voiceRate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = voiceRate,
                    onValueChange = { voiceRate = it },
                    valueRange = 0.6f..1.8f,
                    modifier = Modifier.testTag("profile_voice_rate_slider")
                )
                Text(
                    text = "Voice Pitch: ${String.format(Locale.US, "%.2fx", voicePitch)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = voicePitch,
                    onValueChange = { voicePitch = it },
                    valueRange = 0.6f..1.8f,
                    modifier = Modifier.testTag("profile_voice_pitch_slider")
                )

                Spacer(Modifier.height(10.dp))
                GradientPrimaryButton(
                    text = "Save Preferences",
                    icon = Icons.Rounded.Save,
                    onClick = {
                        onSavePreferences(
                            displayName.trim().ifBlank { "AhxanAI Explorer" },
                            selectedTheme,
                            selectedModel,
                            voiceRate.toDouble(),
                            voicePitch.toDouble()
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_save_prefs_button")
                )
            }
        }

        // Backend Gateway Configuration
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.SettingsEthernet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Backend Server Endpoint",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Used by the Developer API Playground, PayZapi checkout verification, and Admin monthly credit resets.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = backendUrlInput,
                    onValueChange = { backendUrlInput = it },
                    label = { Text("AHXAN_BACKEND_URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_backend_url_input")
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onSaveBackendUrl(backendUrlInput) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("profile_save_backend_button")
                ) {
                    Text("Update Backend URL")
                }
            }
        }

        // Payment History
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "PayZapi Payment History",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (isCheckingOrder) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }

                if (billingFeedback != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = billingFeedback,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearBillingFeedback) { Text("Dismiss") }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (orders.isEmpty()) {
                    Text(
                        text = "No PayZapi transactions yet. Upgrade anytime from Plans & Billing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    orders.forEachIndexed { idx, order ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 10.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        }
                        OrderHistoryRow(
                            order = order,
                            onCheckStatus = { onCheckOrderStatus(order.id) },
                            onOpenCheckout = {
                                if (order.checkoutUrl.isNotBlank()) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(order.checkoutUrl))
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // Session & Account Danger Zone
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Text(
                    text = "Account & Session",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("profile_logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError),
                        border = BorderStroke(1.dp, RoseError.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("profile_delete_account_button")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Delete")
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Account Permanently?") },
            text = {
                Text(
                    "This deletes your AhxanAI Lab user profile and signs you out. Active API keys and synced profile settings will no longer be accessible."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteAccount()
                    },
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) {
                    Text("Delete Account", color = RoseError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProfileStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OrderHistoryRow(
    order: SubscriptionOrder,
    onCheckStatus: () -> Unit,
    onOpenCheckout: () -> Unit
) {
    val badgeColor = when (order.status) {
        "successful" -> EmeraldSuccess
        "pending" -> AmberWarning
        else -> RoseError
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${order.planName} • ₹${order.amountInr}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${order.provider.uppercase()} • ${order.id}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            GlassBadge(label = order.status.uppercase(), color = badgeColor)
        }
        if (order.status == "pending") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onCheckStatus,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("order_check_${order.id}")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Check Payment Status")
                }
                if (order.checkoutUrl.isNotBlank()) {
                    TextButton(
                        onClick = onOpenCheckout,
                        modifier = Modifier.testTag("order_pay_${order.id}")
                    ) {
                        Text("Pay Link")
                    }
                }
            }
        }
    }
}

private fun decodeQrDataUrl(qrData: String): Bitmap? {
    if (qrData.isBlank()) return null
    return runCatching {
        val pureBase64 = qrData.substringAfter("base64,", qrData)
        val bytes = Base64.decode(pureBase64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

@Composable
fun PlansAndPayzapiScreen(
    userProfile: UserProfile?,
    plans: List<SubscriptionPlan>,
    orders: List<SubscriptionOrder>,
    activeCheckout: PayzapiCreateResponse?,
    healthState: BackendHealthUiState,
    backendUrl: String,
    isBusy: Boolean,
    feedback: String?,
    onClearFeedback: () -> Unit,
    onCheckHealth: () -> Unit,
    onSaveBackendUrl: (String) -> Unit,
    onStartCheckout: (planId: String, provider: String) -> Unit,
    onCheckStatus: (orderId: String) -> Unit,
    onVerifyUtr: (orderId: String, utr: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var selectedProvider by remember { mutableStateOf("fampay") }
    var lastCheckedOrderId by remember { mutableStateOf<String?>(null) }
    var showEnterpriseDialog by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlDraft by remember(backendUrl) { mutableStateOf(backendUrl) }
    var utrInput by remember { mutableStateOf("") }

    LaunchedEffect(backendUrl) {
        onCheckHealth()
    }

    val catalogPlans = remember(plans) {
        plans.filter { it.enabled }.sortedBy { it.sortOrder }.ifEmpty { AhxanCatalog.defaultPlans }
    }
    val currentPlanId = userProfile?.planId ?: "free"

    val trackedOrder = remember(orders, activeCheckout, lastCheckedOrderId) {
        val targetId = activeCheckout?.orderId ?: lastCheckedOrderId
        if (targetId != null) orders.firstOrNull { it.id == targetId } else orders.firstOrNull()
    }

    LaunchedEffect(activeCheckout?.orderId) {
        if (activeCheckout != null) {
            lastCheckedOrderId = activeCheckout.orderId
            utrInput = ""
        }
    }

    val providers = remember {
        listOf(
            "fampay" to "FamPay (Default)",
            "paytm" to "Paytm",
            "bharatpe" to "BharatPe",
            "binance" to "Binance Pay"
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("plans_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Subscription Plans & PayZapi",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "UPI / Crypto via PayZapi • Direct /check & UTR verification",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // PayZapi Gateway Health & Endpoint Card
        item {
            GlassCard(
                borderHighlight = healthState is BackendHealthUiState.Online,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val badgeLabel = when (val st = healthState) {
                            is BackendHealthUiState.Online ->
                                if (st.health.payzapiConfigured) "PAYZAPI READY • ${st.health.latencyMs}ms"
                                else "BACKEND ONLINE (MISSING PAYZAPI KEY)"
                            is BackendHealthUiState.Offline -> "GATEWAY OFFLINE"
                            is BackendHealthUiState.Checking -> "CHECKING GATEWAY..."
                            is BackendHealthUiState.Unknown -> "CHECK GATEWAY"
                        }
                        val badgeColor = when (val st = healthState) {
                            is BackendHealthUiState.Online ->
                                if (st.health.payzapiConfigured) EmeraldSuccess else AmberWarning
                            is BackendHealthUiState.Offline -> RoseError
                            else -> CyanPulse
                        }
                        GlassBadge(label = badgeLabel, color = badgeColor)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when (val st = healthState) {
                                is BackendHealthUiState.Online -> "Endpoint: $backendUrl"
                                is BackendHealthUiState.Offline -> "${st.message} ($backendUrl)"
                                else -> "Endpoint: $backendUrl"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            urlDraft = backendUrl
                            showUrlDialog = true
                        }) { Text("Edit URL") }
                        IconButton(
                            onClick = onCheckHealth,
                            modifier = Modifier.testTag("plans_test_health_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Test PayZapi Gateway")
                        }
                    }
                }
            }
        }

        if (feedback != null) {
            item {
                GlassCard(
                    borderHighlight = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = feedback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearFeedback) { Text("OK") }
                    }
                }
            }
        }

        // Active Payment Status, Live QR, UPI Link & Receipt Panel
        if (activeCheckout != null || trackedOrder != null) {
            item {
                val displayOrderId = activeCheckout?.orderId ?: trackedOrder?.id.orEmpty()
                val status = trackedOrder?.status ?: activeCheckout?.status ?: "pending"
                val checkoutUrl = activeCheckout?.checkoutUrl ?: trackedOrder?.checkoutUrl.orEmpty()
                val upiLink = activeCheckout?.upiLink.orEmpty()
                val qrBitmap = remember(activeCheckout?.qrData) {
                    decodeQrDataUrl(activeCheckout?.qrData.orEmpty())
                }
                val planLabel = trackedOrder?.planName ?: (trackedOrder?.planId ?: "PRO").uppercase()
                val amount = activeCheckout?.amountInr ?: trackedOrder?.amountInr ?: 0L
                val payableAmount = activeCheckout?.payableAmount?.takeIf { it > 0.0 } ?: amount.toDouble()
                val statusColor = when (status) {
                    "successful" -> EmeraldSuccess
                    "pending" -> AmberWarning
                    else -> RoseError
                }

                GlassCard(
                    borderHighlight = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (status == "successful") Icons.Rounded.CheckCircle else Icons.Rounded.Payment,
                                contentDescription = null,
                                tint = statusColor
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (status == "successful") "Payment Receipt" else "PayZapi Checkout",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        GlassBadge(label = status.uppercase(), color = statusColor)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Order: $displayOrderId • $planLabel • ₹${if (payableAmount % 1.0 == 0.0) amount.toString() else String.format(Locale.US, "%.2f", payableAmount)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (status == "successful") {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Verified directly via PayZapi. ${trackedOrder?.creditsToGrant ?: 0} credits & plan limits are now active on your account.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldSuccess
                        )
                    } else {
                        if (qrBitmap != null && status == "pending") {
                            Spacer(Modifier.height(12.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White,
                                    modifier = Modifier.padding(4.dp)
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "PayZapi UPI QR Code",
                                        modifier = Modifier
                                            .size(180.dp)
                                            .padding(10.dp)
                                    )
                                }
                                Text(
                                    text = "Scan QR with any UPI app or tap Pay via UPI App below",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (upiLink.isNotBlank() && status == "pending") {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(upiLink))
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("payzapi_open_upi_button")
                                ) {
                                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pay via UPI")
                                }
                            }
                            if (checkoutUrl.isNotBlank() && status == "pending") {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(checkoutUrl))
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("payzapi_open_checkout_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pay Page")
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        GradientPrimaryButton(
                            text = if (isBusy) "Checking..." else "Check Payment Status",
                            icon = Icons.Rounded.Refresh,
                            enabled = !isBusy && displayOrderId.isNotBlank(),
                            onClick = { onCheckStatus(displayOrderId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("payzapi_check_status_button")
                        )

                        if (status == "pending") {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = utrInput,
                                    onValueChange = { utrInput = it },
                                    label = { Text("12-digit UTR / TxHash (Optional)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("payzapi_utr_input")
                                )
                                OutlinedButton(
                                    enabled = !isBusy && utrInput.trim().length >= 6,
                                    onClick = { onVerifyUtr(displayOrderId, utrInput) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("payzapi_verify_utr_button")
                                ) {
                                    Text("Verify UTR")
                                }
                            }
                        }
                    }
                }
            }
        }

        // PayZapi Provider Selector
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Text(
                    text = "PayZapi Payment Provider",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Choose your preferred UPI / crypto rail before creating a PayZapi order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(providers, key = { it.first }) { (id, label) ->
                        FilterChip(
                            selected = selectedProvider == id,
                            onClick = { selectedProvider = id },
                            label = { Text(label) },
                            modifier = Modifier.testTag("provider_chip_$id")
                        )
                    }
                }
            }
        }

        // 6 Subscription Plan Cards
        items(catalogPlans, key = { it.id }) { plan ->
            val isCurrent = plan.id == currentPlanId
            GlassCard(
                borderHighlight = isCurrent || plan.id == "pro",
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = plan.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            if (isCurrent) {
                                Spacer(Modifier.width(8.dp))
                                GlassBadge(label = "ACTIVE", color = EmeraldSuccess)
                            } else if (plan.id == "pro") {
                                Spacer(Modifier.width(8.dp))
                                GlassBadge(label = "POPULAR", color = VioletAurora)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = plan.modelsLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = when {
                            plan.customPricing -> "Custom"
                            plan.priceInr == 0L -> "₹0"
                            else -> "₹${plan.priceInr}/mo"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlanFeatureLine(label = "${plan.creditsPerMonth} credits/mo", modifier = Modifier.weight(1f))
                        PlanFeatureLine(label = "${plan.effectiveVideoLimit()} AI videos/mo", modifier = Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlanFeatureLine(label = "${plan.apiRequestsPerMonth} API reqs/mo", modifier = Modifier.weight(1f))
                        PlanFeatureLine(label = "${plan.maxApiKeys} API keys", modifier = Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(14.dp))
                when {
                    plan.id == "free" -> {
                        OutlinedButton(
                            onClick = {},
                            enabled = false,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("plan_button_free")
                        ) {
                            Text(if (isCurrent) "Current Free Plan" else "Included Baseline Tier")
                        }
                    }
                    plan.customPricing -> {
                        OutlinedButton(
                            onClick = { showEnterpriseDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("plan_button_enterprise")
                        ) {
                            Text("Contact Admin for Custom SLA")
                        }
                    }
                    else -> {
                        GradientPrimaryButton(
                            text = if (isBusy) "Creating Order..." else if (isCurrent) "Renew ${plan.name} (₹${plan.priceInr})" else "Pay via PayZapi (₹${plan.priceInr})",
                            enabled = !isBusy,
                            onClick = {
                                onStartCheckout(plan.id, selectedProvider)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("plan_button_${plan.id}")
                        )
                    }
                }
            }
        }
    }

    if (showEnterpriseDialog) {
        AlertDialog(
            onDismissRequest = { showEnterpriseDialog = false },
            title = { Text("Enterprise Custom Plan") },
            text = {
                Text(
                    "For custom monthly credit pools, dedicated rate limits, and SLA onboarding, reach out to the platform administrator at ahxantalib@gmail.com."
                )
            },
            confirmButton = {
                TextButton(onClick = { showEnterpriseDialog = false }) { Text("Close") }
            }
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("PayZapi Backend URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your deployed HTTPS backend URL where PAYZAPI_API_KEY is configured.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("https://your-backend.onrender.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("plans_backend_url_input")
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showUrlDialog = false
                    onSaveBackendUrl(urlDraft)
                }) { Text("Save & Test") }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PlanFeatureLine(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Verified,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
