package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ProjectExportHelper
import com.example.data.StudioUserSettings
import com.example.model.AiProviderType
import com.example.model.ChatSession
import com.example.model.PromptTemplate
import com.example.model.StudioProject
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.DataState

@Composable
fun PromptLibraryScreen(
    promptsState: DataState<List<PromptTemplate>>,
    onSavePrompt: (PromptTemplate) -> Unit,
    onDeletePrompt: (String) -> Unit,
    onUseInPlayground: (PromptTemplate) -> Unit,
    onImportJson: (String) -> Unit
) {
    val context = LocalContext.current
    val prompts = (promptsState as? DataState.Success)?.data.orEmpty()
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editingPrompt by remember { mutableStateOf<PromptTemplate?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }

    val categories = listOf("All") + prompts.map { it.category }.distinct()
    val filtered = prompts.filter { p ->
        (selectedCategory == "All" || p.category == selectedCategory) &&
            (searchQuery.isBlank() ||
                p.title.contains(searchQuery, ignoreCase = true) ||
                p.promptBody.contains(searchQuery, ignoreCase = true) ||
                p.tags.any { it.contains(searchQuery, ignoreCase = true) })
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Prompt Library", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Organize, tag, import/export, and reuse system prompts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = { showImportDialog = true }) {
                    Icon(Icons.Rounded.Download, contentDescription = "Import prompts JSON")
                }
                if (prompts.isNotEmpty()) {
                    IconButton(onClick = {
                        val json = ProjectExportHelper.promptsToJson(prompts)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "Open Code Studio Prompts")
                            putExtra(Intent.EXTRA_TEXT, json)
                        }
                        context.startActivity(Intent.createChooser(intent, "Export Prompts JSON"))
                    }) {
                        Icon(Icons.Rounded.IosShare, contentDescription = "Export prompts JSON")
                    }
                }
                Button(
                    onClick = {
                        editingPrompt = null
                        showEditDialog = true
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search prompts or tags...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No saved prompts yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(onClick = {
                        editingPrompt = null
                        showEditDialog = true
                    }) { Text("Create Prompt Template") }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = StudioViolet.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = item.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StudioViolet,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = item.promptBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.tags.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.tags.joinToString("  ") { "#$it" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCyan
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onUseInPlayground(item) },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Use")
                                }
                                IconButton(onClick = {
                                    editingPrompt = item
                                    showEditDialog = true
                                }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit prompt")
                                }
                                IconButton(onClick = { onDeletePrompt(item.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete prompt")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        PromptEditorDialog(
            initial = editingPrompt,
            onDismiss = { showEditDialog = false },
            onSave = { template ->
                showEditDialog = false
                onSavePrompt(template)
            }
        )
    }

    if (showImportDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Prompts JSON") },
            text = {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = { Text("Paste JSON array of prompts") },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportDialog = false
                        onImportJson(jsonInput)
                    },
                    enabled = jsonInput.isNotBlank()
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PromptEditorDialog(
    initial: PromptTemplate?,
    onDismiss: () -> Unit,
    onSave: (PromptTemplate) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: "Engineering") }
    var systemInst by remember { mutableStateOf(initial?.systemInstruction.orEmpty()) }
    var body by remember { mutableStateOf(initial?.promptBody.orEmpty()) }
    var tagsCsv by remember { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }
    var model by remember { mutableStateOf(initial?.recommendedModel ?: "gemini-3.8-flash") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Save Prompt Template" else "Edit Prompt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = systemInst, onValueChange = { systemInst = it }, label = { Text("System Instruction") }, minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Prompt Body") }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tagsCsv, onValueChange = { tagsCsv = it }, label = { Text("Tags (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Recommended Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val tags = tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onSave(
                        PromptTemplate(
                            id = initial?.id.orEmpty(),
                            title = title,
                            category = category,
                            systemInstruction = systemInst,
                            promptBody = body,
                            tags = tags,
                            recommendedModel = model
                        )
                    )
                },
                enabled = title.isNotBlank() && body.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ProjectsScreen(
    projectsState: DataState<List<StudioProject>>,
    onOpenProject: (StudioProject) -> Unit,
    onCreateProject: (String, String, String) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    val projects = (projectsState as? DataState.Success)?.data.orEmpty()
    var showCreate by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Projects", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Multi-file Build Studio workspaces", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { showCreate = true }, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("New Project")
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        if (projects.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No saved projects yet. Create one or generate an app in Build Studio.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(projects, key = { it.id }) { proj ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenProject(proj) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proj.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${proj.framework} · ${proj.fileCount} file(s) · Entry: ${proj.entryFile}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCyan
                                )
                                if (proj.description.isNotBlank()) {
                                    Text(proj.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                }
                            }
                            IconButton(onClick = { onDeleteProject(proj.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete project")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var framework by remember { mutableStateOf("HTML / Tailwind") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Create Workspace Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = framework, onValueChange = { framework = it }, label = { Text("Framework") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { showCreate = false; onCreateProject(name, desc, framework) }, enabled = name.isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun HistoryScreen(
    chatsState: DataState<List<ChatSession>>,
    onOpenChat: (ChatSession) -> Unit,
    onDeleteChat: (String) -> Unit
) {
    val chats = (chatsState as? DataState.Success)?.data.orEmpty()
    var query by remember { mutableStateOf("") }
    val filtered = chats.filter {
        query.isBlank() || it.title.contains(query, ignoreCase = true) || it.modelId.contains(query, ignoreCase = true)
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("History", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Synced AI Playground runs & model presets", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Filter sessions by title or model...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No conversation history yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.id }) { session ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChat(session) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${AiProviderType.fromId(session.providerId).displayName} · ${session.modelId} · ${session.messageCount} msgs",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue
                                )
                                if (session.lastMessagePreview.isNotBlank()) {
                                    Text(session.lastMessagePreview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            IconButton(onClick = { onDeleteChat(session.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete chat")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    userEmail: String,
    userName: String,
    settings: StudioUserSettings,
    maskedKeyLookup: (AiProviderType) -> String,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSaveProviderConfig: (AiProviderType, String, String, String) -> Unit,
    onClearProviderKey: (AiProviderType) -> Unit,
    onSignOut: () -> Unit
) {
    var editingProvider by remember { mutableStateOf<AiProviderType?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Settings & Provider Vault", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Theme, endpoint adapters, and Android Keystore encrypted API keys", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(userName.ifBlank { "Developer Account" }, style = MaterialTheme.typography.titleMedium)
                        Text(userEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = onSignOut, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dark Studio Mode", style = MaterialTheme.typography.titleSmall)
                        Text("Deep charcoal surface with electric blue accents", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.darkTheme, onCheckedChange = onToggleDarkTheme)
                }
            }
        }

        item {
            Text("AI Provider Adapters & Encrypted Vault", style = MaterialTheme.typography.titleMedium)
        }

        items(AiProviderType.entries, key = { it.id }) { provider ->
            val keyPreview = if (provider == AiProviderType.GEMINI_AI_LOGIC) {
                "Secured via Firebase App Check (no API key)"
            } else {
                maskedKeyLookup(provider)
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = settings.baseUrlFor(provider),
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlue
                            )
                        }
                        if (provider != AiProviderType.GEMINI_AI_LOGIC) {
                            AssistChip(
                                onClick = { editingProvider = provider },
                                label = { Text("Configure") },
                                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Key: $keyPreview",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (keyPreview.startsWith("Not")) MaterialTheme.colorScheme.onSurfaceVariant else StudioEmerald
                    )
                }
            }
        }
    }

    editingProvider?.let { provider ->
        var url by remember(provider) { mutableStateOf(settings.baseUrlFor(provider)) }
        var customModels by remember(provider) { mutableStateOf(settings.customModelFor(provider)) }
        var newApiKey by remember(provider) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { editingProvider = null },
            title = { Text("Configure ${provider.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = customModels, onValueChange = { customModels = it }, label = { Text("Custom Model IDs (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = newApiKey,
                        onValueChange = { newApiKey = it },
                        label = { Text("API Key (AES-GCM Encrypted)") },
                        placeholder = { Text("Leave blank to keep existing") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { onClearProviderKey(provider) }) {
                        Text("Clear stored API key")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveProviderConfig(provider, url, customModels, newApiKey)
                    editingProvider = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingProvider = null }) { Text("Cancel") }
            }
        )
    }
}
