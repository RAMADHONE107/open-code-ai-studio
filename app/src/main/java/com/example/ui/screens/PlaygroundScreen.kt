package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ProjectExportHelper
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.PendingAttachment
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.DataState
import com.example.viewmodel.StudioUiState

@Composable
fun PlaygroundScreen(
    uiState: StudioUiState,
    messagesState: DataState<List<ChatMessage>>,
    activeSession: ChatSession?,
    onPromptChange: (String) -> Unit,
    onComparePromptChange: (String) -> Unit,
    onToggleCompare: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRerun: () -> Unit,
    onSaveConfig: () -> Unit,
    onAttach: (PendingAttachment?) -> Unit,
    onOpenConfigPanel: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val messages = (messagesState as? DataState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size, uiState.streamingText) {
        if (messages.isNotEmpty() || uiState.streamingText.isNotEmpty()) {
            val target = (messages.size + if (uiState.isStreaming) 1 else 0 - 1).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    // Zero-permission Android Photo Picker for multimodal image attachments
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            readAttachmentFromUri(context, uri, isImage = true)?.let(onAttach)
        }
    }

    // Zero-permission Document Picker (SAF) for code/text/markdown/JSON attachments
    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            readAttachmentFromUri(context, uri, isImage = false)?.let(onAttach)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // AI Studio-style compact action & model status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ElectricBlue.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f)),
                modifier = Modifier.clickable { onOpenConfigPanel() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(StudioEmerald)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${uiState.params.provider.displayName} · ${uiState.params.modelId}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            AssistChip(
                onClick = onToggleCompare,
                label = { Text(if (uiState.isCompareMode) "Compare: ON" else "Compare") },
                leadingIcon = {
                    Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            )
            AssistChip(
                onClick = onRerun,
                label = { Text("Re-run") },
                leadingIcon = {
                    Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            )
            AssistChip(
                onClick = onSaveConfig,
                label = { Text("Save") },
                leadingIcon = {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            )
            if (activeSession != null && messages.isNotEmpty()) {
                AssistChip(
                    onClick = {
                        val intent = ProjectExportHelper.exportChatAsMarkdown(context, activeSession, messages)
                        context.startActivity(android.content.Intent.createChooser(intent, "Export Chat Markdown"))
                    },
                    label = { Text("Export") },
                    leadingIcon = {
                        Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                )
            }
        }

        // Main conversation / empty studio area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                messagesState is DataState.Loading && uiState.activeChatId != null -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                messages.isEmpty() && !uiState.isStreaming -> {
                    PlaygroundEmptyState(
                        providerName = uiState.params.provider.displayName,
                        modelName = uiState.params.modelId,
                        onSelectTemplate = onPromptChange,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(messages, key = { it.id.ifBlank { it.hashCode().toString() } }) { message ->
                            ChatTurnCard(
                                message = message,
                                onCopy = {
                                    copyToClipboard(context, message.content)
                                    onShowMessage("Copied response to clipboard.")
                                }
                            )
                        }
                        if (uiState.isStreaming) {
                            item(key = "streaming_turn") {
                                StreamingTurnCard(text = uiState.streamingText)
                            }
                        }
                        if (uiState.isCompareMode && uiState.compareOutput.isNotBlank()) {
                            item(key = "compare_output") {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = StudioViolet.copy(alpha = 0.12f)
                                    ),
                                    border = BorderStroke(1.dp, StudioViolet.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "PROMPT B COMPARISON OUTPUT",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioViolet
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(uiState.compareOutput, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Prompt editor & multimodal composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                AnimatedVisibility(visible = uiState.pendingAttachment != null) {
                    uiState.pendingAttachment?.let { att ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioCyan.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${att.name} (${att.sizeBytes / 1024} KB)",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                IconButton(onClick = { onAttach(null) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = uiState.isCompareMode) {
                    OutlinedTextField(
                        value = uiState.comparePromptInput,
                        onValueChange = onComparePromptChange,
                        label = { Text("Prompt B (A/B Comparison)") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    )
                }

                OutlinedTextField(
                    value = uiState.promptInput,
                    onValueChange = onPromptChange,
                    placeholder = { Text("Write a prompt, paste code, or attach an image/file...") },
                    minLines = 2,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("prompt_input_field")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = "Attach image")
                        }
                        IconButton(
                            onClick = {
                                docPicker.launch(arrayOf("text/*", "application/json", "application/javascript"))
                            }
                        ) {
                            Icon(Icons.Rounded.AttachFile, contentDescription = "Attach code or text file")
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "T=${String.format(java.util.Locale.US, "%.1f", uiState.params.temperature)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        if (uiState.isStreaming) {
                            FilledIconButton(
                                onClick = onStop,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("stop_stream_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = "Stop streaming")
                            }
                        } else {
                            Button(
                                onClick = onSend,
                                enabled = uiState.promptInput.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("send_prompt_button")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaygroundEmptyState(
    providerName: String,
    modelName: String,
    onSelectTemplate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val quickTemplates = listOf(
        "Architect Clean Kotlin API" to "Design a clean Ktor + OkHttp SSE streaming client in Kotlin with proper CancellationException handling.",
        "Debug & Optimize SQL" to "Analyze why a composite index query slows down at 10M rows and propose a zero-downtime migration.",
        "Build OpenCode Task Spec" to "Write a structured OpenCode coding task prompt to add JWT refresh middleware with unit tests."
    )

    Column(
        modifier = modifier
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(18.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_studio_1796208343279),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.background.copy(alpha = 0.9f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
            ) {
                Text(
                    text = "AI Playground Ready",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$providerName · $modelName",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricBlue
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            quickTemplates.forEach { (title, prompt) ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectTemplate(prompt) }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatTurnCard(
    message: ChatMessage,
    onCopy: () -> Unit
) {
    val isUser = message.role == "user"
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isUser) {
                ElectricBlue.copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            1.dp,
            if (isUser) ElectricBlue.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUser) "USER" else "MODEL",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUser) ElectricBlue else StudioViolet
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isUser && message.latencyMs > 0L) {
                        Text(
                            text = "${message.latencyMs}ms · ~${message.tokenEstimate} tok",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy message",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (!message.attachmentName.isNullOrBlank()) {
                Text(
                    text = "Attached: ${message.attachmentName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StudioCyan,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StreamingTurnCard(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("STREAMING RESPONSE", style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (text.isBlank()) "Thinking..." else "$text▍",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private fun readAttachmentFromUri(
    context: Context,
    uri: Uri,
    isImage: Boolean
): PendingAttachment? {
    return runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: if (isImage) "image/jpeg" else "text/plain"
        var name = "attachment"
        var size = 0L
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (isImage || mime.startsWith("image/")) {
            PendingAttachment(
                name = name,
                mimeType = mime,
                imageBytes = bytes.takeIf { it.size <= 18_000_000 },
                sizeBytes = bytes.size.toLong()
            )
        } else {
            PendingAttachment(
                name = name,
                mimeType = mime,
                textContent = String(bytes, Charsets.UTF_8).take(48000),
                sizeBytes = bytes.size.toLong()
            )
        }
    }.getOrNull()
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Open Code Studio", text))
}
