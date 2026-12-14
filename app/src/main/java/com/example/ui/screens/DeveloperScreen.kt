package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AiModelConfig
import com.example.data.model.UserProfile
import com.example.ui.components.GlassBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.copyTextToClipboard
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.RoseError
import com.example.ui.theme.VioletAurora
import com.example.ui.viewmodel.BackendHealthUiState
import com.example.ui.viewmodel.DeveloperBillingViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperScreen(
    viewModel: DeveloperBillingViewModel,
    userProfile: UserProfile?,
    models: List<AiModelConfig>,
    backendUrl: String,
    onSaveBackendUrl: (String) -> Unit,
    onOpenPlans: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalGlassPalette.current
    val apiKeys by viewModel.apiKeys.collectAsStateWithLifecycle()
    val apiLogs by viewModel.apiLogs.collectAsStateWithLifecycle()
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val oneTimeKey by viewModel.oneTimeGeneratedKey.collectAsStateWithLifecycle()
    val playgroundResult by viewModel.playgroundResult.collectAsStateWithLifecycle()
    val healthState by viewModel.healthState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateKeyDialog by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlDraft by remember(backendUrl) { mutableStateOf(backendUrl) }
    var newKeyName by remember { mutableStateOf("") }

    var playgroundKey by remember { mutableStateOf("") }
    var selectedEndpoint by remember { mutableStateOf("/api/v1/chat/completions") }
    var selectedModel by remember { mutableStateOf("gemini-4-hydrogen") }
    var playgroundPrompt by remember { mutableStateOf("Explain liquid glass UI in 2 sentences.") }
    var codeLangTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(backendUrl) {
        viewModel.checkBackendHealth(backendUrl)
    }

    val currentPlan = plans.firstOrNull { it.id == (userProfile?.planId ?: "free") }
    val maxKeys = currentPlan?.maxApiKeys ?: 1L
    val totalReq = apiLogs.size.toLong().coerceAtLeast(userProfile?.apiRequestsUsed ?: 0L)
    val successReq = apiLogs.count { it.success }.toLong()
    val failedReq = apiLogs.count { !it.success }.toLong()

    val endpoints = remember {
        listOf(
            "/api/v1/chat/completions",
            "/api/v1/images/generations",
            "/api/v1/audio/speech",
            "/api/v1/audio/transcriptions"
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
            Column(modifier = Modifier.widthIn(max = 840.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AhxanAI Developer API", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Gateway: $backendUrl",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenPlans,
                        modifier = Modifier.testTag("dev_billing_button")
                    ) {
                        Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Billing")
                    }
                }

                Spacer(Modifier.height(10.dp))
                GlassCard(
                    borderHighlight = healthState is BackendHealthUiState.Online,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val badgeText = when (val st = healthState) {
                                is BackendHealthUiState.Unknown -> "NOT TESTED"
                                is BackendHealthUiState.Checking -> "CHECKING..."
                                is BackendHealthUiState.Online -> "API ONLINE • ${st.health.latencyMs}ms"
                                is BackendHealthUiState.Offline -> "API OFFLINE"
                            }
                            val badgeColor = when (healthState) {
                                is BackendHealthUiState.Online -> EmeraldSuccess
                                is BackendHealthUiState.Offline -> RoseError
                                else -> CyanPulse
                            }
                            GlassBadge(label = badgeText, color = badgeColor)
                            Spacer(Modifier.height(6.dp))
                            val detail = when (val st = healthState) {
                                is BackendHealthUiState.Online ->
                                    "PayZapi: ${if (st.health.payzapiConfigured) "Ready" else "Missing PAYZAPI_API_KEY"} • Developer AI: ${if (st.health.upstreamAiConfigured) "Ready" else "Missing GEMINI_API_KEY"}"
                                is BackendHealthUiState.Offline ->
                                    "${st.message}. Tap Edit URL to enter your deployed HTTPS backend URL."
                                is BackendHealthUiState.Checking ->
                                    "Pinging $backendUrl/health..."
                                is BackendHealthUiState.Unknown ->
                                    "Tap Test API to verify gateway health."
                            }
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = {
                                urlDraft = backendUrl
                                showUrlDialog = true
                            }) {
                                Text("Edit URL")
                            }
                            IconButton(
                                onClick = { viewModel.checkBackendHealth(backendUrl) },
                                modifier = Modifier.testTag("dev_test_health_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Test API health")
                            }
                        }
                    }
                }

                if (feedback != null) {
                    Spacer(Modifier.height(10.dp))
                    GlassCard(borderHighlight = true, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(feedback.orEmpty(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.clearFeedback() }) { Text("OK") }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                // Analytics Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassCard(modifier = Modifier.weight(1f)) {
                        Text("Requests", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$totalReq / ${userProfile?.apiRequestsLimit ?: 100}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    GlassCard(modifier = Modifier.weight(1f)) {
                        Text("Success / Fail", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$successReq / $failedReq", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.success)
                    }
                    GlassCard(modifier = Modifier.weight(1f)) {
                        Text("Credits", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${userProfile?.creditsBalance ?: 100}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = CyanPulse)
                    }
                }

                Spacer(Modifier.height(14.dp))
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("API Keys") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Playground") })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Docs & Logs") })
                }
            }
        }

        when (selectedTab) {
            0 -> {
                item {
                    Column(modifier = Modifier.widthIn(max = 840.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val activeCount = apiKeys.count { !it.revoked }
                            Text(
                                text = "Active Keys: $activeCount / $maxKeys (${currentPlan?.name ?: "FREE"})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            GradientPrimaryButton(
                                text = "New Key",
                                icon = Icons.Rounded.Add,
                                onClick = {
                                    newKeyName = ""
                                    showCreateKeyDialog = true
                                },
                                modifier = Modifier.testTag("dev_create_key_button")
                            )
                        }
                    }
                }
                if (apiKeys.isEmpty()) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 840.dp)
                        ) {
                            Text("No API keys yet", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Generate an ax_live_... key to call AhxanAI endpoints from your apps and servers. Keys are SHA-256 hashed and shown only once.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(apiKeys, key = { it.id }) { key ->
                        GlassCard(
                            borderHighlight = !key.revoked,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 840.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Rounded.Key, contentDescription = null, tint = if (key.revoked) MaterialTheme.colorScheme.error else CyanPulse)
                                    Column {
                                        Text(key.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${key.keyPrefix} • ${key.requestsCount} requests",
                                            fontFamily = JetBrainsMonoFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (key.revoked) {
                                    GlassBadge(label = "REVOKED", color = MaterialTheme.colorScheme.error)
                                } else {
                                    OutlinedButton(
                                        onClick = { viewModel.revokeApiKey(key.id) },
                                        modifier = Modifier.testTag("dev_revoke_key_${key.id}")
                                    ) {
                                        Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Revoke")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp)
                    ) {
                        Text("API Playground", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(endpoints) { ep ->
                                FilterChip(
                                    selected = selectedEndpoint == ep,
                                    onClick = { selectedEndpoint = ep },
                                    label = { Text(ep.removePrefix("/api/v1")) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val selectableModels = models.filter { it.enabled }.ifEmpty { emptyList() }
                        if (selectableModels.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(selectableModels, key = { it.modelId }) { m ->
                                    FilterChip(
                                        selected = selectedModel == m.modelId,
                                        onClick = { selectedModel = m.modelId },
                                        label = { Text(m.modelId) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        OutlinedTextField(
                            value = playgroundKey,
                            onValueChange = { playgroundKey = it },
                            label = { Text("Authorization Bearer Key (ax_live_...)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_playground_key_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = playgroundPrompt,
                            onValueChange = { playgroundPrompt = it },
                            label = { Text("Prompt / Input Payload") },
                            minLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_playground_prompt_input")
                        )
                        Spacer(Modifier.height(12.dp))
                        GradientPrimaryButton(
                            text = if (isBusy) "Calling Endpoint..." else "Send POST Request",
                            icon = Icons.Rounded.PlayArrow,
                            enabled = !isBusy && playgroundKey.isNotBlank() && playgroundPrompt.isNotBlank(),
                            onClick = {
                                viewModel.runPlayground(
                                    backendUrl = backendUrl,
                                    apiKey = playgroundKey.trim(),
                                    endpoint = selectedEndpoint,
                                    modelId = selectedModel,
                                    prompt = playgroundPrompt
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dev_playground_send_button")
                        )
                        if (playgroundResult != null) {
                            Spacer(Modifier.height(14.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.codeBg,
                                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "HTTP ${playgroundResult!!.statusCode} • ${playgroundResult!!.latencyMs} ms",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanPulse
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = playgroundResult!!.body,
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = androidx.compose.ui.graphics.Color(0xFFE2E8F0)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                item {
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 840.dp)
                    ) {
                        Text("API Documentation & SDK Examples", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "AhxanAI API routes requests through a managed gateway powered by configured upstream AI providers. All endpoints require Authorization: Bearer YOUR_AHXANAI_API_KEY.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("cURL", "JavaScript", "Python").forEachIndexed { idx, label ->
                                FilterChip(
                                    selected = codeLangTab == idx,
                                    onClick = { codeLangTab = idx },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val snippet = when (codeLangTab) {
                            0 -> """curl -X POST "$backendUrl$selectedEndpoint" \
  -H "Authorization: Bearer YOUR_AHXANAI_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"model":"$selectedModel","messages":[{"role":"user","content":"Hello AhxanAI"}]}'"""
                            1 -> """const res = await fetch("$backendUrl$selectedEndpoint", {
  method: "POST",
  headers: {
    "Authorization": "Bearer YOUR_AHXANAI_API_KEY",
    "Content-Type": "application/json"
  },
  body: JSON.stringify({
    model: "$selectedModel",
    messages: [{ role: "user", content: "Hello AhxanAI" }]
  })
});
console.log(await res.json());"""
                            else -> """import requests
r = requests.post(
    "$backendUrl$selectedEndpoint",
    headers={"Authorization": "Bearer YOUR_AHXANAI_API_KEY"},
    json={"model": "$selectedModel", "messages": [{"role": "user", "content": "Hello AhxanAI"}]}
)
print(r.json())"""
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.codeBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(selectedEndpoint, style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                                    IconButton(
                                        onClick = { copyTextToClipboard(context, "Code example", snippet) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy snippet", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = snippet,
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = androidx.compose.ui.graphics.Color(0xFFE2E8F0)
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = "Recent API Request History",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.widthIn(max = 840.dp)
                    )
                }
                if (apiLogs.isEmpty()) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 840.dp)
                        ) {
                            Text("No API requests logged yet.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    items(apiLogs, key = { it.id }) { log ->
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
                                Column {
                                    Text(log.endpoint, fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall)
                                    Text("${log.modelId} • ${log.latencyMs}ms • ${log.creditsCharged} cr", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                GlassBadge(
                                    label = "HTTP ${log.statusCode}",
                                    color = if (log.success) palette.success else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateKeyDialog) {
        AlertDialog(
            onDismissRequest = { showCreateKeyDialog = false },
            title = { Text("Create Developer API Key") },
            text = {
                OutlinedTextField(
                    value = newKeyName,
                    onValueChange = { newKeyName = it },
                    label = { Text("Key label (e.g., Mobile Prod)") },
                    singleLine = true,
                    modifier = Modifier.testTag("dev_key_name_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCreateKeyDialog = false
                        viewModel.createApiKey(newKeyName, maxKeys)
                    },
                    modifier = Modifier.testTag("dev_confirm_create_key")
                ) { Text("Generate") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateKeyDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (oneTimeKey != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Save Your API Key Now") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "For security, this secret key is shown ONLY ONCE and only its SHA-256 hash is stored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VioletAurora
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.codeBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = oneTimeKey!!.rawKey,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = CyanPulse,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyTextToClipboard(context, "AhxanAI API Key", oneTimeKey!!.rawKey)
                    playgroundKey = oneTimeKey!!.rawKey
                    viewModel.dismissOneTimeKey()
                }) { Text("Copy & Close") }
            }
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Backend Gateway URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your deployed HTTPS backend URL (e.g. Render or Cloud Run URL) for API Playground and PayZapi.",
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
                            .testTag("dev_backend_url_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUrlDialog = false
                        onSaveBackendUrl(urlDraft)
                        viewModel.checkBackendHealth(urlDraft)
                    },
                    modifier = Modifier.testTag("dev_save_backend_url_button")
                ) { Text("Save & Test") }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text("Cancel") }
            }
        )
    }
}
