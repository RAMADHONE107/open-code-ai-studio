package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AgentAuthMode
import com.example.model.AgentConfig
import com.example.model.AgentSessionRecord
import com.example.model.AgentType
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.AgentLiveState
import com.example.viewmodel.DataState
import com.example.viewmodel.StudioUiState

@Composable
fun AgentsWorkspaceScreen(
    modeFilter: AgentType?, // null = Control Center (all), OPENCODE, or HERMES
    uiState: StudioUiState,
    agentsState: DataState<List<AgentConfig>>,
    sessionsState: DataState<List<AgentSessionRecord>>,
    onSelectAgent: (String) -> Unit,
    onSaveAgent: (
        existingId: String,
        name: String,
        agentType: AgentType,
        endpointUrl: String,
        workspacePath: String,
        modelOverride: String,
        authMode: AgentAuthMode,
        notes: String,
        username: String,
        secret: String
    ) -> Unit,
    onDeleteAgent: (String) -> Unit,
    onCheckHealth: (AgentConfig) -> Unit,
    onCreateRemoteSession: (AgentConfig, String) -> Unit,
    onSelectRemoteSession: (String, String) -> Unit,
    onDispatchInstruction: (AgentConfig, String) -> Unit
) {
    val allAgents = (agentsState as? DataState.Success)?.data.orEmpty()
    val filteredAgents = if (modeFilter == null) allAgents else allAgents.filter { it.agentType == modeFilter.key }
    val allSessions = (sessionsState as? DataState.Success)?.data.orEmpty()
    val filteredSessions = if (modeFilter == null) allSessions else allSessions.filter { it.agentType == modeFilter.key }

    val selectedAgent = filteredAgents.firstOrNull { it.id == uiState.selectedAgentId }
        ?: filteredAgents.firstOrNull()

    var editingAgent by remember { mutableStateOf<AgentConfig?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var instructionInput by remember { mutableStateOf("") }

    val headerTitle = when (modeFilter) {
        AgentType.OPENCODE -> "OpenCode Integration"
        AgentType.HERMES -> "Hermes Agent Integration"
        else -> "AI Agent Control Center"
    }
    val headerSubtitle = when (modeFilter) {
        AgentType.OPENCODE -> "Headless coding agent via opencode serve REST & SSE API"
        AgentType.HERMES -> "Nous Research autonomous agent via /v1/chat/completions & /api/sessions"
        else -> "Manage OpenCode, Hermes Agent, and Custom HTTP Agent adapters"
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_agent_mesh_1796208342103),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(headerTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(headerSubtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        onClick = {
                            editingAgent = null
                            showAddDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("add_agent_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }

        // Official protocol quick-setup guide
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = if (modeFilter == AgentType.HERMES) "Hermes Server CLI Reference" else "OpenCode & Agent CLI Reference",
                        style = MaterialTheme.typography.titleSmall,
                        color = StudioCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when (modeFilter) {
                            AgentType.OPENCODE -> "Run `opencode serve --port 4096 --hostname 0.0.0.0` on your host. From Android emulator, connect to `http://10.0.2.2:4096`. Optional Basic Auth via OPENCODE_SERVER_PASSWORD."
                            AgentType.HERMES -> "Start Nous Hermes API Server (`hermes gateway` / API server port 8000). Connect via `http://10.0.2.2:8000` (or LAN IP) using `/health`, `/api/sessions`, and `/v1/chat/completions`."
                            else -> "All external agents use real HTTP/SSE endpoints. Connection stays Offline until a live health check succeeds."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (filteredAgents.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Hub, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No agent endpoints configured", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Add an OpenCode server, Hermes Agent server, or custom HTTP adapter to start remote coding sessions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = {
                            editingAgent = null
                            showAddDialog = true
                        }) {
                            Text("Configure ${modeFilter?.displayName ?: "Agent"}")
                        }
                    }
                }
            }
        } else {
            items(filteredAgents, key = { it.id }) { agent ->
                val live = uiState.agentLiveMap[agent.id] ?: AgentLiveState()
                val isSelected = selectedAgent?.id == agent.id
                AgentCard(
                    agent = agent,
                    live = live,
                    isSelected = isSelected,
                    onSelect = { onSelectAgent(agent.id) },
                    onCheckHealth = { onCheckHealth(agent) },
                    onEdit = {
                        editingAgent = agent
                        showAddDialog = true
                    },
                    onDelete = { onDeleteAgent(agent.id) }
                )
            }
        }

        // Active Agent Console
        if (selectedAgent != null) {
            val live = uiState.agentLiveMap[selectedAgent.id] ?: AgentLiveState()
            item {
                AgentConsoleCard(
                    agent = selectedAgent,
                    live = live,
                    instructionInput = instructionInput,
                    onInstructionChange = { instructionInput = it },
                    onCreateSession = { onCreateRemoteSession(selectedAgent, "Studio Task ${System.currentTimeMillis() % 1000}") },
                    onSelectSession = { sid -> onSelectRemoteSession(selectedAgent.id, sid) },
                    onSend = {
                        val text = instructionInput
                        instructionInput = ""
                        onDispatchInstruction(selectedAgent, text)
                    }
                )
            }
        }

        // Persisted Task History
        if (filteredSessions.isNotEmpty()) {
            item {
                Text(
                    text = "Task & Session History",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(filteredSessions, key = { it.id }) { rec ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(rec.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                text = rec.status,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rec.status == "ERROR") StudioRose else StudioEmerald
                            )
                        }
                        Text(
                            text = "${rec.agentType} · Session: ${rec.externalSessionId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue
                        )
                        if (rec.lastSummary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = rec.lastSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AgentConfigDialog(
            initial = editingAgent,
            defaultType = modeFilter ?: AgentType.OPENCODE,
            onDismiss = { showAddDialog = false },
            onSave = { name, type, url, workspace, model, authMode, notes, user, secret ->
                showAddDialog = false
                onSaveAgent(
                    editingAgent?.id.orEmpty(),
                    name, type, url, workspace, model, authMode, notes, user, secret
                )
            }
        )
    }
}

@Composable
private fun AgentCard(
    agent: AgentConfig,
    live: AgentLiveState,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onCheckHealth: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isOnline = live.health?.online == true
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) ElectricBlue.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            1.dp,
            if (isSelected) ElectricBlue else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(agent.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${AgentType.fromKey(agent.agentType).displayName} · ${agent.endpointUrl}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (live.checkingHealth) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (isOnline) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = if (isOnline) "Online" else "Offline",
                            tint = if (isOnline) StudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isOnline) "Connected" else "Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOnline) StudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (agent.workspacePath.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Workspace: ${agent.workspacePath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan
                )
            }

            if (!live.healthError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = live.healthError,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioRose
                )
            } else if (live.health != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${live.health.statusLabel} · ${live.health.discoveredSessions.size} remote session(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioEmerald
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCheckHealth, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Test Connection")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit agent")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete agent")
                }
            }
        }
    }
}

@Composable
private fun AgentConsoleCard(
    agent: AgentConfig,
    live: AgentLiveState,
    instructionInput: String,
    onInstructionChange: (String) -> Unit,
    onCreateSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onSend: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Execution Console · ${agent.name}", style = MaterialTheme.typography.titleSmall)
                }
                AssistChip(
                    onClick = onCreateSession,
                    label = { Text("New Session") },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp)) }
                )
            }

            val discovered = live.health?.discoveredSessions.orEmpty()
            if (discovered.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    discovered.forEach { sess ->
                        FilterChip(
                            selected = sess.id == live.activeRemoteSessionId,
                            onClick = { onSelectSession(sess.id) },
                            label = { Text(sess.title.take(24), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            } else if (live.activeRemoteSessionId.isNotBlank()) {
                Text(
                    text = "Active Session ID: ${live.activeRemoteSessionId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan
                )
            }

            if (live.activityLogs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        live.activityLogs.takeLast(6).forEach { logLine ->
                            Text(logLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (live.changedFiles.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioViolet.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, StudioViolet.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Modified Files", style = MaterialTheme.typography.labelSmall, color = StudioViolet)
                        live.changedFiles.forEach { (path, summary) ->
                            Text("• $path ($summary)", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (live.streamOutput.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = live.streamOutput,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = instructionInput,
                onValueChange = onInstructionChange,
                placeholder = { Text("Send coding or autonomous task to ${agent.name}...") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onSend,
                    enabled = instructionInput.isNotBlank() && !live.isRunning,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (live.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Running...")
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Dispatch Task")
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentConfigDialog(
    initial: AgentConfig?,
    defaultType: AgentType,
    onDismiss: () -> Unit,
    onSave: (String, AgentType, String, String, String, AgentAuthMode, String, String, String) -> Unit
) {
    var agentType by remember {
        mutableStateOf(initial?.let { AgentType.fromKey(it.agentType) } ?: defaultType)
    }
    var name by remember { mutableStateOf(initial?.name ?: agentType.displayName) }
    var endpointUrl by remember {
        mutableStateOf(
            initial?.endpointUrl ?: when (agentType) {
                AgentType.OPENCODE -> "http://10.0.2.2:4096"
                AgentType.HERMES -> "http://10.0.2.2:8000"
                AgentType.CUSTOM_HTTP -> "http://10.0.2.2:8080"
            }
        )
    }
    var workspacePath by remember { mutableStateOf(initial?.workspacePath.orEmpty()) }
    var modelOverride by remember { mutableStateOf(initial?.modelOverride.orEmpty()) }
    var authMode by remember { mutableStateOf(initial?.let { AgentAuthMode.fromKey(it.authMode) } ?: AgentAuthMode.NONE) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var username by remember { mutableStateOf(if (agentType == AgentType.OPENCODE) "opencode" else "") }
    var secret by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Connect External Agent" else "Edit Agent") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AgentType.entries.forEach { t ->
                        FilterChip(
                            selected = agentType == t,
                            onClick = {
                                agentType = t
                                if (initial == null) {
                                    name = t.displayName
                                    endpointUrl = "http://10.0.2.2:${t.defaultPort}"
                                }
                            },
                            label = { Text(t.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = endpointUrl,
                    onValueChange = { endpointUrl = it },
                    label = { Text("Server Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = workspacePath,
                    onValueChange = { workspacePath = it },
                    label = { Text("Workspace Path / Profile (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modelOverride,
                    onValueChange = { modelOverride = it },
                    label = { Text("Model Override (e.g. anthropic/claude-sonnet-4)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AgentAuthMode.entries.forEach { mode ->
                        FilterChip(
                            selected = authMode == mode,
                            onClick = { authMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
                if (authMode == AgentAuthMode.BASIC) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Basic Auth Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (authMode != AgentAuthMode.NONE) {
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { secret = it },
                        label = { Text(if (authMode == AgentAuthMode.BASIC) "Password (Encrypted)" else "Bearer Token (Encrypted)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, agentType, endpointUrl, workspacePath, modelOverride, authMode, notes, username, secret)
                },
                enabled = name.isNotBlank() && endpointUrl.isNotBlank()
            ) { Text("Save Agent") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
