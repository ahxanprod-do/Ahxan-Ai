package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AhxanCatalog
import com.example.data.model.AiModelConfig
import com.example.data.model.AiToolConfig
import com.example.data.model.AppConfig
import com.example.data.model.SubscriptionPlan
import com.example.data.model.UserProfile
import com.example.ui.components.GlassBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RoseError
import com.example.ui.viewmodel.AdminViewModel

@Composable
fun AdminScreen(
    viewModel: AdminViewModel,
    isAdmin: Boolean,
    models: List<AiModelConfig>,
    toolsConfig: List<AiToolConfig>,
    plans: List<SubscriptionPlan>,
    appConfig: AppConfig,
    backendUrl: String,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    if (!isAdmin) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassCard(
                borderHighlight = true,
                modifier = Modifier.widthIn(max = 460.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Restricted access",
                    tint = RoseError,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Admin Privileges Required",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "This console is verified by Firestore security rules and requires an authorized AhxanAI Lab administrator account.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                GradientPrimaryButton(
                    text = "Return to Workspace",
                    onClick = onBack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_unauthorized_back_button")
                )
            }
        }
        return
    }

    val users by viewModel.users.collectAsStateWithLifecycle()
    val allOrders by viewModel.allOrders.collectAsStateWithLifecycle()
    val allApiKeys by viewModel.allApiKeys.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val adminMessage by viewModel.adminMessage.collectAsStateWithLifecycle()

    val sections = remember {
        listOf("Users", "Models", "Tools", "API Keys", "Plans", "Payments", "App & Logs")
    }
    var selectedSection by remember { mutableIntStateOf(0) }
    var userSearch by remember { mutableStateOf("") }
    var orderSearch by remember { mutableStateOf("") }
    var editingUser by remember { mutableStateOf<UserProfile?>(null) }
    var showAddModelDialog by remember { mutableStateOf(false) }

    val activeModels = remember(models) { models.ifEmpty { AhxanCatalog.defaultModels } }
    val activePlans = remember(plans) {
        plans.sortedBy { it.sortOrder }.ifEmpty { AhxanCatalog.defaultPlans }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 900.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("admin_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Admin Management Console",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Server-verified Firestore rules & audit trail",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (adminMessage != null) {
            item {
                GlassCard(
                    borderHighlight = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 900.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = adminMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.clearMessage() }) { Text("Dismiss") }
                    }
                }
            }
        }

        // Section Chips
        item {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 900.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sections.size) { index ->
                    FilterChip(
                        selected = selectedSection == index,
                        onClick = { selectedSection = index },
                        label = { Text(sections[index]) },
                        modifier = Modifier.testTag("admin_tab_${sections[index].lowercase().replace(" ", "_")}")
                    )
                }
            }
        }

        when (selectedSection) {
            0 -> {
                // Users
                item {
                    OutlinedTextField(
                        value = userSearch,
                        onValueChange = { userSearch = it },
                        placeholder = { Text("Search users by name, email, or plan...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp)
                            .testTag("admin_user_search_input")
                    )
                }
                val filtered = users.filter { u ->
                    userSearch.isBlank() ||
                        u.displayName.contains(userSearch, ignoreCase = true) ||
                        u.email.contains(userSearch, ignoreCase = true) ||
                        u.planId.contains(userSearch, ignoreCase = true)
                }
                items(filtered, key = { it.userId.ifBlank { it.id } }) { user ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = user.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = user.email,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassBadge(label = user.planId.uppercase())
                                    GlassBadge(label = "${user.creditsBalance} cr")
                                    GlassBadge(
                                        label = if (user.suspended) "SUSPENDED" else user.role.uppercase(),
                                        color = if (user.suspended) RoseError else EmeraldSuccess
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { editingUser = user },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(44.dp)
                                    .testTag("admin_edit_user_${user.userId}")
                            ) {
                                Text("Manage")
                            }
                        }
                    }
                }
            }

            1 -> {
                // Models
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        GradientPrimaryButton(
                            text = "Add Model",
                            icon = Icons.Rounded.Add,
                            onClick = { showAddModelDialog = true },
                            modifier = Modifier.testTag("admin_add_model_button")
                        )
                    }
                }
                items(activeModels, key = { it.modelId }) { model ->
                    AdminModelCard(model = model, onSave = { viewModel.saveModel(it) })
                }
            }

            2 -> {
                // Tools
                items(AhxanCatalog.tools, key = { it.toolId }) { spec ->
                    val override = toolsConfig.firstOrNull { it.toolId == spec.toolId }
                    AdminToolCard(
                        toolId = spec.toolId,
                        toolName = spec.name,
                        initialEnabled = override?.enabled ?: true,
                        initialCost = override?.creditCost ?: spec.defaultCreditCost,
                        initialModelId = override?.assignedModelId ?: spec.defaultModelId,
                        onSave = { enabled, cost, modelId ->
                            viewModel.toggleTool(spec.toolId, spec.name, enabled, cost, modelId)
                        }
                    )
                }
            }

            3 -> {
                // API Keys
                if (allApiKeys.isEmpty()) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 900.dp)
                        ) {
                            Text(
                                text = "No Developer API keys registered yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(allApiKeys, key = { "${it.userId}_${it.id}" }) { key ->
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 900.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = key.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${key.keyPrefix}... • uid: ${key.userId.take(10)} • ${key.requestsCount} reqs",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.revokeUserApiKey(key.userId, key.id, !key.revoked)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(44.dp)
                                        .testTag("admin_toggle_key_${key.id}")
                                ) {
                                    Text(if (key.revoked) "Restore" else "Revoke")
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                // Plans + Monthly Credit Reset
                item {
                    GlassCard(
                        borderHighlight = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp)
                    ) {
                        Text(
                            text = "Monthly Credit Reset Job",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Calls backend /api/admin/monthly-reset using Firebase Admin privileges to replenish user balances.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        GradientPrimaryButton(
                            text = "Trigger Monthly Credit Reset",
                            icon = Icons.Rounded.Refresh,
                            onClick = { viewModel.triggerMonthlyReset(backendUrl) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_monthly_reset_button")
                        )
                    }
                }
                items(activePlans, key = { it.id }) { plan ->
                    AdminPlanCard(plan = plan, onSave = { viewModel.savePlan(it) })
                }
            }

            5 -> {
                // PayZapi Orders
                item {
                    OutlinedTextField(
                        value = orderSearch,
                        onValueChange = { orderSearch = it },
                        placeholder = { Text("Search orders by ID, plan, provider, or status...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp)
                            .testTag("admin_order_search_input")
                    )
                }
                val filteredOrders = allOrders.filter { o ->
                    orderSearch.isBlank() ||
                        o.id.contains(orderSearch, ignoreCase = true) ||
                        o.planId.contains(orderSearch, ignoreCase = true) ||
                        o.provider.contains(orderSearch, ignoreCase = true) ||
                        o.status.contains(orderSearch, ignoreCase = true)
                }
                if (filteredOrders.isEmpty()) {
                    item {
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 900.dp)
                        ) {
                            Text(
                                text = "No matching PayZapi orders found.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filteredOrders, key = { "${it.userId}_${it.id}" }) { order ->
                        val tint = when (order.status) {
                            "successful" -> EmeraldSuccess
                            "pending" -> AmberWarning
                            else -> RoseError
                        }
                        GlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 900.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${order.planName} • ₹${order.amountInr} (${order.provider.uppercase()})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${order.id} • uid: ${order.userId.take(10)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                GlassBadge(label = order.status.uppercase(), color = tint)
                            }
                        }
                    }
                }
            }

            6 -> {
                // App Config & Audit Logs
                item {
                    AdminAppConfigCard(
                        appConfig = appConfig,
                        onSave = { viewModel.saveAppConfig(it) }
                    )
                }
                item {
                    Text(
                        text = "Audit Logs (${auditLogs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp)
                            .padding(top = 4.dp)
                    )
                }
                items(auditLogs, key = { it.id }) { log ->
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 900.dp)
                    ) {
                        Text(
                            text = "${log.action} • ${log.targetType}:${log.targetId}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${log.details} — by ${log.adminEmail.ifBlank { log.adminUid }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // Edit User Dialog
    editingUser?.let { target ->
        var creditsText by remember(target.userId) { mutableStateOf(target.creditsBalance.toString()) }
        var role by remember(target.userId) { mutableStateOf(target.role) }
        var suspended by remember(target.userId) { mutableStateOf(target.suspended) }
        AlertDialog(
            onDismissRequest = { editingUser = null },
            title = { Text("Manage ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target.email, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = creditsText,
                        onValueChange = { creditsText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Credits Balance") },
                        singleLine = true,
                        modifier = Modifier.testTag("admin_user_credits_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = role == "user",
                            onClick = { role = "user" },
                            label = { Text("User") }
                        )
                        FilterChip(
                            selected = role == "admin",
                            onClick = { role = "admin" },
                            label = { Text("Admin") }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Suspended")
                        Switch(checked = suspended, onCheckedChange = { suspended = it })
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val credits = creditsText.toLongOrNull() ?: target.creditsBalance
                        viewModel.updateUser(target.userId, suspended, role, credits)
                        editingUser = null
                    },
                    modifier = Modifier.testTag("admin_save_user_button")
                ) {
                    Text("Save & Audit")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingUser = null }) { Text("Cancel") }
            }
        )
    }

    if (showAddModelDialog) {
        var modelId by remember { mutableStateOf("") }
        var displayName by remember { mutableStateOf("") }
        var costText by remember { mutableStateOf("2") }
        var rpmText by remember { mutableStateOf("30") }
        AlertDialog(
            onDismissRequest = { showAddModelDialog = false },
            title = { Text("Register AI Model") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("Model ID (e.g. gemini-4-hydrogen)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("Display Name") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it.filter { c -> c.isDigit() } },
                        label = { Text("Credit Cost") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = rpmText,
                        onValueChange = { rpmText = it.filter { c -> c.isDigit() } },
                        label = { Text("Rate Limit (RPM)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleanId = modelId.trim()
                        if (cleanId.isNotEmpty()) {
                            viewModel.saveModel(
                                AiModelConfig(
                                    id = cleanId,
                                    modelId = cleanId,
                                    displayName = displayName.trim().ifBlank { cleanId },
                                    creditCost = costText.toLongOrNull() ?: 2L,
                                    rateLimitRpm = (rpmText.toLongOrNull() ?: 30L).coerceAtLeast(1L)
                                )
                            )
                        }
                        showAddModelDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAddModelDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdminModelCard(model: AiModelConfig, onSave: (AiModelConfig) -> Unit) {
    var enabled by remember(model.enabled) { mutableStateOf(model.enabled) }
    var costText by remember(model.creditCost) { mutableStateOf(model.creditCost.toString()) }
    var rpmText by remember(model.rateLimitRpm) { mutableStateOf(model.rateLimitRpm.toString()) }
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(model.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${model.modelId} • ${model.providerName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = costText,
                onValueChange = { costText = it.filter { c -> c.isDigit() } },
                label = { Text("Credits") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = rpmText,
                onValueChange = { rpmText = it.filter { c -> c.isDigit() } },
                label = { Text("RPM") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = {
                    onSave(
                        model.copy(
                            enabled = enabled,
                            creditCost = costText.toLongOrNull() ?: model.creditCost,
                            rateLimitRpm = (rpmText.toLongOrNull() ?: model.rateLimitRpm).coerceAtLeast(1L)
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(52.dp)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = "Save model")
            }
        }
    }
}

@Composable
private fun AdminToolCard(
    toolId: String,
    toolName: String,
    initialEnabled: Boolean,
    initialCost: Long,
    initialModelId: String,
    onSave: (enabled: Boolean, cost: Long, modelId: String) -> Unit
) {
    var enabled by remember(initialEnabled) { mutableStateOf(initialEnabled) }
    var costText by remember(initialCost) { mutableStateOf(initialCost.toString()) }
    var modelId by remember(initialModelId) { mutableStateOf(initialModelId) }
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(toolName, style = MaterialTheme.typography.titleSmall)
                Text(
                    toolId,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = costText,
                onValueChange = { costText = it.filter { c -> c.isDigit() } },
                label = { Text("Credits") },
                singleLine = true,
                modifier = Modifier.weight(0.7f)
            )
            OutlinedTextField(
                value = modelId,
                onValueChange = { modelId = it },
                label = { Text("Model ID") },
                singleLine = true,
                modifier = Modifier.weight(1.3f)
            )
            OutlinedButton(
                onClick = {
                    onSave(
                        enabled,
                        costText.toLongOrNull() ?: initialCost,
                        modelId.trim().ifBlank { initialModelId }
                    )
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(52.dp)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = "Save tool")
            }
        }
    }
}

@Composable
private fun AdminPlanCard(plan: SubscriptionPlan, onSave: (SubscriptionPlan) -> Unit) {
    var priceText by remember(plan.priceInr) { mutableStateOf(plan.priceInr.toString()) }
    var creditsText by remember(plan.creditsPerMonth) { mutableStateOf(plan.creditsPerMonth.toString()) }
    var apiReqsText by remember(plan.apiRequestsPerMonth) { mutableStateOf(plan.apiRequestsPerMonth.toString()) }
    var videoLimitText by remember(plan.videoLimitPerMonth, plan.id) {
        mutableStateOf(plan.effectiveVideoLimit().toString())
    }
    var enabled by remember(plan.enabled) { mutableStateOf(plan.enabled) }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${plan.name} (${plan.id})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Switch(checked = enabled, onCheckedChange = { enabled = it })
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = priceText,
                onValueChange = { priceText = it.filter { c -> c.isDigit() } },
                label = { Text("INR ₹") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = creditsText,
                onValueChange = { creditsText = it.filter { c -> c.isDigit() } },
                label = { Text("Credits/mo") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = apiReqsText,
                onValueChange = { apiReqsText = it.filter { c -> c.isDigit() } },
                label = { Text("API/mo") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = videoLimitText,
                onValueChange = { videoLimitText = it.filter { c -> c.isDigit() } },
                label = { Text("Videos/mo") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                onSave(
                    plan.copy(
                        priceInr = priceText.toLongOrNull() ?: plan.priceInr,
                        creditsPerMonth = creditsText.toLongOrNull() ?: plan.creditsPerMonth,
                        apiRequestsPerMonth = apiReqsText.toLongOrNull() ?: plan.apiRequestsPerMonth,
                        videoLimitPerMonth = videoLimitText.toLongOrNull() ?: plan.effectiveVideoLimit(),
                        enabled = enabled
                    )
                )
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
        ) {
            Text("Save ${plan.name} Plan")
        }
    }
}

@Composable
private fun AdminAppConfigCard(appConfig: AppConfig, onSave: (AppConfig) -> Unit) {
    var maintenanceMode by remember(appConfig.maintenanceMode) { mutableStateOf(appConfig.maintenanceMode) }
    var maintenanceMessage by remember(appConfig.maintenanceMessage) { mutableStateOf(appConfig.maintenanceMessage) }
    var bannerEnabled by remember(appConfig.bannerEnabled) { mutableStateOf(appConfig.bannerEnabled) }
    var bannerTitle by remember(appConfig.bannerTitle) { mutableStateOf(appConfig.bannerTitle) }
    var bannerSubtitle by remember(appConfig.bannerSubtitle) { mutableStateOf(appConfig.bannerSubtitle) }
    var announcementText by remember(appConfig.announcementText) { mutableStateOf(appConfig.announcementText) }
    var faqsSummary by remember(appConfig.faqsSummary) { mutableStateOf(appConfig.faqsSummary) }

    GlassCard(
        borderHighlight = true,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 900.dp)
    ) {
        Text(
            text = "App Banner, Maintenance & FAQs",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Maintenance Mode")
            Switch(checked = maintenanceMode, onCheckedChange = { maintenanceMode = it })
        }
        OutlinedTextField(
            value = maintenanceMessage,
            onValueChange = { maintenanceMessage = it },
            label = { Text("Maintenance Message") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Home Hero Banner Enabled")
            Switch(checked = bannerEnabled, onCheckedChange = { bannerEnabled = it })
        }
        OutlinedTextField(
            value = bannerTitle,
            onValueChange = { bannerTitle = it },
            label = { Text("Banner Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = bannerSubtitle,
            onValueChange = { bannerSubtitle = it },
            label = { Text("Banner Subtitle") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = announcementText,
            onValueChange = { announcementText = it },
            label = { Text("Global Announcement") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = faqsSummary,
            onValueChange = { faqsSummary = it },
            label = { Text("FAQs Summary") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        GradientPrimaryButton(
            text = "Publish App Config",
            icon = Icons.Rounded.Save,
            onClick = {
                onSave(
                    appConfig.copy(
                        maintenanceMode = maintenanceMode,
                        maintenanceMessage = maintenanceMessage,
                        bannerEnabled = bannerEnabled,
                        bannerTitle = bannerTitle,
                        bannerSubtitle = bannerSubtitle,
                        announcementText = announcementText,
                        faqsSummary = faqsSummary
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_publish_config_button")
        )
    }
}
