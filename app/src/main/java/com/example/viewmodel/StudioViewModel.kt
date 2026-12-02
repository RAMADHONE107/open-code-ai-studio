package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.agents.AgentAdapterRegistry
import com.example.agents.AgentHealthStatus
import com.example.agents.AgentStreamEvent
import com.example.ai.AiProviderRouter
import com.example.ai.AiStreamEvent
import com.example.data.ProjectExportHelper
import com.example.data.StudioFirestoreRepository
import com.example.data.StudioPreferences
import com.example.data.StudioUserSettings
import com.example.model.AgentAuthMode
import com.example.model.AgentConfig
import com.example.model.AgentSessionRecord
import com.example.model.AgentSessionStatus
import com.example.model.AgentType
import com.example.model.AiProviderType
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.PendingAttachment
import com.example.model.PlaygroundParameters
import com.example.model.ProjectFile
import com.example.model.PromptTemplate
import com.example.model.SafetyPreset
import com.example.model.StudioDestination
import com.example.model.StudioProject
import com.example.security.EncryptedSecretVault
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

sealed interface DataState<out T> {
    data object Loading : DataState<Nothing>
    data class Success<T>(val data: T) : DataState<T>
    data class Error(val message: String) : DataState<Nothing>
}

data class AgentLiveState(
    val checkingHealth: Boolean = false,
    val health: AgentHealthStatus? = null,
    val healthError: String? = null,
    val isRunning: Boolean = false,
    val activeRemoteSessionId: String = "",
    val activeLocalSessionDocId: String = "",
    val streamOutput: String = "",
    val activityLogs: List<String> = emptyList(),
    val changedFiles: List<Pair<String, String>> = emptyList()
)

data class StudioUiState(
    val destination: StudioDestination = StudioDestination.PLAYGROUND,
    val isConfigPanelOpen: Boolean = false,
    val activeChatId: String? = null,
    val activeChatTitle: String = "New Prompt",
    val params: PlaygroundParameters = PlaygroundParameters(),
    val promptInput: String = "",
    val comparePromptInput: String = "",
    val isCompareMode: Boolean = false,
    val compareOutput: String = "",
    val isStreaming: Boolean = false,
    val streamingText: String = "",
    val pendingAttachment: PendingAttachment? = null,
    val discoveredModels: Map<String, List<String>> = emptyMap(),
    val isFetchingModels: Boolean = false,
    val activeProjectId: String? = null,
    val activeFileId: String? = null,
    val buildAiStreaming: Boolean = false,
    val buildAiStatus: String = "",
    val selectedAgentId: String? = null,
    val agentLiveMap: Map<String, AgentLiveState> = emptyMap(),
    val statusBanner: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(
    private val repository: StudioFirestoreRepository,
    private val preferences: StudioPreferences,
    private val secretVault: EncryptedSecretVault,
    private val currentUserId: String,
    private val aiRouter: AiProviderRouter = AiProviderRouter(),
    private val agentRegistry: AgentAdapterRegistry = AgentAdapterRegistry()
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val userSettings: StateFlow<StudioUserSettings> = preferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = StudioUserSettings()
        )

    private fun <T> Flow<List<T>>.toDataState(tagLabel: String): StateFlow<DataState<List<T>>> =
        map<List<T>, DataState<List<T>>> { DataState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $tagLabel", rootError)
                emit(DataState.Error(rootError.message ?: "Failed to load $tagLabel"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = DataState.Loading
            )

    val chatsState: StateFlow<DataState<List<ChatSession>>> =
        repository.observeChats(currentUserId).toDataState("chats")

    val activeMessagesState: StateFlow<DataState<List<ChatMessage>>> =
        uiState.map { it.activeChatId }
            .flatMapLatest { chatId ->
                if (chatId.isNullOrBlank()) flowOf(emptyList())
                else repository.observeMessages(currentUserId, chatId)
            }
            .toDataState("messages")

    val promptsState: StateFlow<DataState<List<PromptTemplate>>> =
        repository.observePrompts(currentUserId).toDataState("prompts")

    val projectsState: StateFlow<DataState<List<StudioProject>>> =
        repository.observeProjects(currentUserId).toDataState("projects")

    val activeProjectFilesState: StateFlow<DataState<List<ProjectFile>>> =
        uiState.map { it.activeProjectId }
            .flatMapLatest { projectId ->
                if (projectId.isNullOrBlank()) flowOf(emptyList())
                else repository.observeProjectFiles(currentUserId, projectId)
            }
            .toDataState("project files")

    val agentsState: StateFlow<DataState<List<AgentConfig>>> =
        repository.observeAgents(currentUserId).toDataState("agents")

    val agentSessionsState: StateFlow<DataState<List<AgentSessionRecord>>> =
        repository.observeAgentSessions(currentUserId).toDataState("agent sessions")

    private var streamJob: Job? = null
    private var agentJob: Job? = null
    private var buildJob: Job? = null

    fun navigateTo(destination: StudioDestination) {
        _uiState.update { it.copy(destination = destination, errorMessage = null) }
    }

    fun toggleConfigPanel(open: Boolean? = null) {
        _uiState.update { state ->
            state.copy(isConfigPanelOpen = open ?: !state.isConfigPanelOpen)
        }
    }

    fun clearNotices() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(statusBanner = message, errorMessage = null) }
    }

    fun showError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun startNewChat() {
        streamJob?.cancel()
        _uiState.update {
            it.copy(
                destination = StudioDestination.PLAYGROUND,
                activeChatId = null,
                activeChatTitle = "New Prompt",
                promptInput = "",
                streamingText = "",
                isStreaming = false,
                pendingAttachment = null,
                errorMessage = null
            )
        }
    }

    fun openChatSession(session: ChatSession) {
        streamJob?.cancel()
        val provider = AiProviderType.fromId(session.providerId)
        _uiState.update {
            it.copy(
                destination = StudioDestination.PLAYGROUND,
                activeChatId = session.id,
                activeChatTitle = session.title,
                isStreaming = false,
                streamingText = "",
                params = it.params.copy(
                    provider = provider,
                    modelId = session.modelId,
                    systemInstruction = session.systemInstruction,
                    temperature = session.temperature.toFloat(),
                    topP = session.topP.toFloat(),
                    topK = session.topK.toInt(),
                    maxOutputTokens = session.maxOutputTokens.toInt(),
                    jsonMode = session.jsonMode,
                    functionCallingEnabled = session.functionCallingEnabled,
                    safetyPreset = SafetyPreset.fromKey(session.safetyLevel)
                ),
                errorMessage = null
            )
        }
    }

    fun updateParameters(transform: (PlaygroundParameters) -> PlaygroundParameters) {
        _uiState.update { it.copy(params = transform(it.params)) }
    }

    fun selectProvider(provider: AiProviderType) {
        val customModel = userSettings.value.customModelFor(provider)
        val firstModel = customModel.split(",").firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
            ?: discoveredModelsFor(provider).firstOrNull()
            ?: provider.defaultModels.first()
        _uiState.update {
            it.copy(
                params = it.params.copy(provider = provider, modelId = firstModel)
            )
        }
    }

    fun discoveredModelsFor(provider: AiProviderType): List<String> {
        val discovered = _uiState.value.discoveredModels[provider.id].orEmpty()
        val custom = userSettings.value.customModelFor(provider)
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        return (discovered + custom + provider.defaultModels).distinct()
    }

    fun refreshProviderModels(provider: AiProviderType) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, errorMessage = null) }
            val baseUrl = userSettings.value.baseUrlFor(provider)
            val apiKey = secretVault.getSecret(EncryptedSecretVault.providerSecretKey(provider.id))
            val result = aiRouter.fetchModels(provider, baseUrl, apiKey)
            result.onSuccess { models ->
                _uiState.update { state ->
                    state.copy(
                        isFetchingModels = false,
                        discoveredModels = state.discoveredModels + (provider.id to models),
                        statusBanner = "Loaded ${models.size} models from ${provider.displayName}."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFetchingModels = false,
                        errorMessage = err.localizedMessage ?: "Failed to query models from ${provider.displayName}."
                    )
                }
            }
        }
    }

    fun updatePromptInput(text: String) {
        _uiState.update { it.copy(promptInput = text) }
    }

    fun updateComparePromptInput(text: String) {
        _uiState.update { it.copy(comparePromptInput = text) }
    }

    fun toggleCompareMode() {
        _uiState.update { it.copy(isCompareMode = !it.isCompareMode, compareOutput = "") }
    }

    fun setPendingAttachment(attachment: PendingAttachment?) {
        _uiState.update { it.copy(pendingAttachment = attachment) }
    }

    fun updateChatTitle(newTitle: String) {
        _uiState.update { it.copy(activeChatTitle = newTitle) }
        val chatId = _uiState.value.activeChatId ?: return
        val existingMessages = (activeMessagesState.value as? DataState.Success)?.data.orEmpty()
        viewModelScope.launch {
            repository.updateChatConfig(
                chatId = chatId,
                title = newTitle,
                params = _uiState.value.params,
                messageCount = existingMessages.size.toLong(),
                lastPreview = existingMessages.lastOrNull()?.content.orEmpty()
            )
        }
    }

    fun saveCurrentChatConfiguration() {
        viewModelScope.launch {
            val state = _uiState.value
            val existingMessages = (activeMessagesState.value as? DataState.Success)?.data.orEmpty()
            val chatId = state.activeChatId
            if (chatId.isNullOrBlank()) {
                val created = repository.createChatSession(state.activeChatTitle, state.params)
                created.onSuccess { newId ->
                    _uiState.update {
                        it.copy(activeChatId = newId, statusBanner = "Configuration saved to workspace.")
                    }
                }.onFailure { e ->
                    showError(e.localizedMessage ?: "Failed to save configuration.")
                }
            } else {
                repository.updateChatConfig(
                    chatId = chatId,
                    title = state.activeChatTitle,
                    params = state.params,
                    messageCount = existingMessages.size.toLong(),
                    lastPreview = existingMessages.lastOrNull()?.content.orEmpty()
                ).onSuccess {
                    showMessage("Session configuration updated.")
                }.onFailure { e ->
                    showError(e.localizedMessage ?: "Failed to update configuration.")
                }
            }
        }
    }

    fun sendPlaygroundPrompt(overridePrompt: String? = null) {
        val state = _uiState.value
        val prompt = (overridePrompt ?: state.promptInput).trim()
        if (prompt.isBlank() || state.isStreaming) return

        val attachment = state.pendingAttachment
        val params = state.params
        val currentHistory = (activeMessagesState.value as? DataState.Success)?.data.orEmpty()

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isStreaming = true,
                    streamingText = "",
                    errorMessage = null,
                    promptInput = if (overridePrompt == null) "" else it.promptInput,
                    pendingAttachment = null
                )
            }

            try {
                val chatId = state.activeChatId ?: run {
                    val autoTitle = prompt.lineSequence().firstOrNull()?.take(48)?.ifBlank { "New Prompt" }
                        ?: "New Prompt"
                    val created = repository.createChatSession(autoTitle, params).getOrThrow()
                    _uiState.update { it.copy(activeChatId = created, activeChatTitle = autoTitle) }
                    created
                }

                repository.appendChatMessage(
                    chatId = chatId,
                    role = "user",
                    content = prompt,
                    attachmentName = attachment?.name,
                    attachmentType = attachment?.mimeType,
                    tokenEstimate = (prompt.length / 4L).coerceAtLeast(1L)
                ).getOrThrow()

                val baseUrl = userSettings.value.baseUrlFor(params.provider)
                val apiKey = secretVault.getSecret(EncryptedSecretVault.providerSecretKey(params.provider.id))

                var completedText = ""
                var latencyMs = 0L
                var tokenEst = 0L

                aiRouter.streamChat(
                    params = params,
                    history = currentHistory,
                    userPrompt = prompt,
                    attachment = attachment,
                    baseUrl = baseUrl,
                    apiKey = apiKey
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Delta -> {
                            _uiState.update { it.copy(streamingText = event.text) }
                        }
                        is AiStreamEvent.Completed -> {
                            completedText = event.fullText
                            latencyMs = event.latencyMs
                            tokenEst = event.tokenEstimate
                        }
                    }
                }

                if (completedText.isNotBlank()) {
                    repository.appendChatMessage(
                        chatId = chatId,
                        role = "model",
                        content = completedText,
                        tokenEstimate = tokenEst,
                        latencyMs = latencyMs
                    )
                    repository.updateChatConfig(
                        chatId = chatId,
                        title = _uiState.value.activeChatTitle,
                        params = params,
                        messageCount = (currentHistory.size + 2).toLong(),
                        lastPreview = completedText.take(280)
                    )
                }

                // Optional A/B Prompt Comparison run
                if (_uiState.value.isCompareMode && _uiState.value.comparePromptInput.isNotBlank()) {
                    val altPrompt = _uiState.value.comparePromptInput.trim()
                    val altBuffer = StringBuilder()
                    aiRouter.streamChat(
                        params = params,
                        history = emptyList(),
                        userPrompt = altPrompt,
                        attachment = null,
                        baseUrl = baseUrl,
                        apiKey = apiKey
                    ).collect { event ->
                        when (event) {
                            is AiStreamEvent.Delta -> _uiState.update { it.copy(compareOutput = event.text) }
                            is AiStreamEvent.Completed -> altBuffer.append(event.fullText)
                        }
                    }
                    if (altBuffer.isNotEmpty()) {
                        _uiState.update { it.copy(compareOutput = altBuffer.toString()) }
                    }
                }

                _uiState.update { it.copy(isStreaming = false, streamingText = "") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Playground inference failed", e)
                _uiState.update {
                    it.copy(
                        isStreaming = false,
                        streamingText = "",
                        errorMessage = e.localizedMessage ?: "Inference failed."
                    )
                }
            }
        }
    }

    fun rerunLastPrompt() {
        val messages = (activeMessagesState.value as? DataState.Success)?.data.orEmpty()
        val lastUserMsg = messages.lastOrNull { it.role == "user" }
        if (lastUserMsg != null) {
            sendPlaygroundPrompt(overridePrompt = lastUserMsg.content)
        } else {
            showError("No previous user prompt in this session to re-run.")
        }
    }

    fun stopStreaming() {
        streamJob?.cancel()
        _uiState.update { it.copy(isStreaming = false) }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            repository.deleteChatSession(chatId)
                .onSuccess {
                    if (_uiState.value.activeChatId == chatId) startNewChat()
                    showMessage("Session deleted.")
                }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to delete session.") }
        }
    }

    // --- Prompt Library ---

    fun savePrompt(template: PromptTemplate) {
        viewModelScope.launch {
            repository.savePromptTemplate(template)
                .onSuccess { showMessage("Prompt saved to library.") }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to save prompt.") }
        }
    }

    fun deletePrompt(promptId: String) {
        viewModelScope.launch {
            repository.deletePromptTemplate(promptId)
                .onSuccess { showMessage("Prompt removed.") }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to delete prompt.") }
        }
    }

    fun loadPromptIntoPlayground(template: PromptTemplate) {
        _uiState.update {
            it.copy(
                destination = StudioDestination.PLAYGROUND,
                promptInput = template.promptBody,
                params = it.params.copy(
                    systemInstruction = template.systemInstruction.ifBlank { it.params.systemInstruction },
                    modelId = template.recommendedModel.ifBlank { it.params.modelId }
                ),
                statusBanner = "Loaded \"${template.title}\" into Playground."
            )
        }
    }

    fun importPromptsJson(rawJson: String) {
        viewModelScope.launch {
            ProjectExportHelper.parsePromptsJson(rawJson)
                .onSuccess { items ->
                    var saved = 0
                    items.forEach { item ->
                        if (repository.savePromptTemplate(item).isSuccess) saved++
                    }
                    showMessage("Imported $saved prompt(s).")
                }
                .onFailure { e ->
                    showError(e.localizedMessage ?: "Invalid Prompt JSON format.")
                }
        }
    }

    // --- Build Studio ---

    fun selectProject(project: StudioProject) {
        _uiState.update {
            it.copy(
                destination = StudioDestination.BUILD_STUDIO,
                activeProjectId = project.id,
                activeFileId = null
            )
        }
    }

    fun selectProjectFile(fileId: String) {
        _uiState.update { it.copy(activeFileId = fileId) }
    }

    fun createEmptyProject(name: String, description: String, framework: String) {
        viewModelScope.launch {
            val starterFile = when {
                framework.contains("HTML", ignoreCase = true) -> ProjectFile(
                    path = "index.html",
                    language = "html",
                    content = """
                        <!DOCTYPE html>
                        <html lang="en">
                        <head>
                          <meta charset="UTF-8" />
                          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                          <title>$name</title>
                          <style>
                            body { font-family: system-ui, sans-serif; background: #0B0E14; color: #F1F5F9; margin: 0; padding: 24px; }
                            .card { background: #121722; border: 1px solid #283248; border-radius: 14px; padding: 20px; }
                            h1 { color: #60A5FA; margin-top: 0; }
                          </style>
                        </head>
                        <body>
                          <div class="card">
                            <h1>$name</h1>
                            <p>${description.ifBlank { "Built with Open Code Studio" }}</p>
                          </div>
                        </body>
                        </html>
                    """.trimIndent()
                )
                framework.contains("Kotlin", ignoreCase = true) -> ProjectFile(
                    path = "Main.kt",
                    language = "kotlin",
                    content = "fun main() {\n    println(\"Hello from $name — Open Code Studio\")\n}\n"
                )
                else -> ProjectFile(
                    path = "src/index.ts",
                    language = "typescript",
                    content = "export function main() {\n  console.log(\"$name initialized\");\n}\n"
                )
            }
            repository.createProjectWithFiles(
                name = name,
                description = description,
                framework = framework,
                entryFile = starterFile.path,
                files = listOf(starterFile)
            ).onSuccess { newId ->
                _uiState.update {
                    it.copy(
                        destination = StudioDestination.BUILD_STUDIO,
                        activeProjectId = newId,
                        activeFileId = null,
                        statusBanner = "Project \"$name\" created."
                    )
                }
            }.onFailure { e ->
                showError(e.localizedMessage ?: "Failed to create project.")
            }
        }
    }

    fun generateProjectWithAi(
        projectName: String,
        framework: String,
        prompt: String
    ) {
        if (prompt.isBlank()) return
        buildJob?.cancel()
        buildJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    buildAiStreaming = true,
                    buildAiStatus = "Generating multi-file architecture with ${_uiState.value.params.modelId}...",
                    errorMessage = null
                )
            }
            try {
                val params = _uiState.value.params.copy(
                    jsonMode = true,
                    maxOutputTokens = maxOf(_uiState.value.params.maxOutputTokens, 4096),
                    systemInstruction = """
                        You are Open Code Studio Build Engine. Generate a complete, clean multi-file project.
                        Respond ONLY with raw JSON matching:
                        {
                          "entryFile": "index.html",
                          "files": [
                            { "path": "index.html", "language": "html", "content": "..." },
                            { "path": "app.js", "language": "javascript", "content": "..." }
                          ]
                        }
                    """.trimIndent()
                )
                val fullPrompt = "Build a $framework project named \"$projectName\". Requirements:\n$prompt"
                val baseUrl = userSettings.value.baseUrlFor(params.provider)
                val apiKey = secretVault.getSecret(EncryptedSecretVault.providerSecretKey(params.provider.id))

                var rawResponse = ""
                aiRouter.streamChat(params, emptyList(), fullPrompt, null, baseUrl, apiKey).collect { ev ->
                    if (ev is AiStreamEvent.Completed) rawResponse = ev.fullText
                }

                val parsedFiles = parseGeneratedFilesJson(rawResponse)
                val entry = parsedFiles.firstOrNull()?.path ?: "index.html"
                val projId = repository.createProjectWithFiles(
                    name = projectName.ifBlank { "AI Studio App" },
                    description = prompt.take(220),
                    framework = framework,
                    entryFile = entry,
                    files = parsedFiles
                ).getOrThrow()

                _uiState.update {
                    it.copy(
                        buildAiStreaming = false,
                        buildAiStatus = "Generated ${parsedFiles.size} files.",
                        activeProjectId = projId,
                        activeFileId = null,
                        destination = StudioDestination.BUILD_STUDIO
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Build Studio generation failed", e)
                _uiState.update {
                    it.copy(
                        buildAiStreaming = false,
                        buildAiStatus = "",
                        errorMessage = e.localizedMessage ?: "Code generation failed."
                    )
                }
            }
        }
    }

    fun runAiFileAction(
        actionLabel: String,
        file: ProjectFile,
        extraInstruction: String = ""
    ) {
        val projectId = _uiState.value.activeProjectId ?: return
        buildJob?.cancel()
        buildJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    buildAiStreaming = true,
                    buildAiStatus = "$actionLabel on ${file.path}...",
                    errorMessage = null
                )
            }
            try {
                val params = _uiState.value.params.copy(
                    jsonMode = false,
                    systemInstruction = when (actionLabel) {
                        "Explain" -> "Explain the architecture, data flow, and edge cases of this source file concisely."
                        "Debug" -> "Identify bugs, race conditions, or security issues in this file and return the corrected full source code."
                        "Refactor" -> "Refactor this file for clean architecture, readability, and type safety. Return only the improved full file content without markdown fences."
                        else -> "Apply the requested code edit and return the complete updated file content without markdown fences."
                    }
                )
                val prompt = buildString {
                    append("File: ${file.path} (${file.language})\n")
                    if (extraInstruction.isNotBlank()) append("Instruction: $extraInstruction\n")
                    append("\n```\n${file.content}\n```")
                }
                val baseUrl = userSettings.value.baseUrlFor(params.provider)
                val apiKey = secretVault.getSecret(EncryptedSecretVault.providerSecretKey(params.provider.id))

                var output = ""
                aiRouter.streamChat(params, emptyList(), prompt, null, baseUrl, apiKey).collect { ev ->
                    if (ev is AiStreamEvent.Completed) output = ev.fullText
                }

                if (actionLabel == "Explain") {
                    _uiState.update {
                        it.copy(
                            buildAiStreaming = false,
                            buildAiStatus = output
                        )
                    }
                } else {
                    val cleaned = stripMarkdownFence(output)
                    repository.saveProjectFile(projectId, file.copy(content = cleaned))
                        .onSuccess {
                            _uiState.update {
                                it.copy(
                                    buildAiStreaming = false,
                                    buildAiStatus = "$actionLabel applied to ${file.path}."
                                )
                            }
                        }
                        .onFailure { e ->
                            showError(e.localizedMessage ?: "Failed to save updated file.")
                        }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        buildAiStreaming = false,
                        buildAiStatus = "",
                        errorMessage = e.localizedMessage ?: "AI code action failed."
                    )
                }
            }
        }
    }

    fun saveProjectFileContent(projectId: String, file: ProjectFile, totalCountIfNew: Long? = null) {
        viewModelScope.launch {
            repository.saveProjectFile(projectId, file, totalCountIfNew)
                .onSuccess { newId ->
                    _uiState.update { it.copy(activeFileId = newId, statusBanner = "Saved ${file.path}") }
                }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to save file.") }
        }
    }

    fun deleteProjectFile(projectId: String, fileId: String, remainingCount: Long) {
        viewModelScope.launch {
            repository.deleteProjectFile(projectId, fileId, remainingCount)
                .onSuccess {
                    _uiState.update { it.copy(activeFileId = null, statusBanner = "File removed.") }
                }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to delete file.") }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
                .onSuccess {
                    if (_uiState.value.activeProjectId == projectId) {
                        _uiState.update { it.copy(activeProjectId = null, activeFileId = null) }
                    }
                    showMessage("Project deleted.")
                }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to delete project.") }
        }
    }

    // --- External Agents (OpenCode, Hermes Agent, Custom HTTP) ---

    fun selectAgent(agentId: String) {
        _uiState.update { it.copy(selectedAgentId = agentId) }
    }

    fun saveAgentProfile(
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
    ) {
        viewModelScope.launch {
            val config = AgentConfig(
                id = existingId,
                name = name,
                agentType = agentType.key,
                endpointUrl = endpointUrl,
                workspacePath = workspacePath,
                modelOverride = modelOverride,
                authMode = authMode.key,
                notes = notes
            )
            repository.saveAgentConfig(config)
                .onSuccess { savedId ->
                    if (username.isNotBlank()) {
                        secretVault.putSecret(EncryptedSecretVault.agentUsernameKey(savedId), username)
                    }
                    if (secret.isNotBlank()) {
                        secretVault.putSecret(EncryptedSecretVault.agentTokenKey(savedId), secret)
                    }
                    _uiState.update {
                        it.copy(
                            selectedAgentId = savedId,
                            statusBanner = "Agent \"$name\" saved (credentials encrypted on-device)."
                        )
                    }
                }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to save agent configuration.") }
        }
    }

    fun deleteAgent(agentId: String) {
        viewModelScope.launch {
            secretVault.removeSecret(EncryptedSecretVault.agentUsernameKey(agentId))
            secretVault.removeSecret(EncryptedSecretVault.agentTokenKey(agentId))
            repository.deleteAgentConfig(agentId)
                .onSuccess {
                    if (_uiState.value.selectedAgentId == agentId) {
                        _uiState.update { it.copy(selectedAgentId = null) }
                    }
                    showMessage("Agent removed.")
                }
                .onFailure { e -> showError(e.localizedMessage ?: "Failed to delete agent.") }
        }
    }

    fun checkAgentHealth(agent: AgentConfig) {
        viewModelScope.launch {
            updateAgentLive(agent.id) { it.copy(checkingHealth = true, healthError = null) }
            val adapter = agentRegistry.adapterFor(AgentType.fromKey(agent.agentType))
            val user = secretVault.getSecret(EncryptedSecretVault.agentUsernameKey(agent.id))
            val secret = secretVault.getSecret(EncryptedSecretVault.agentTokenKey(agent.id))
            adapter.checkHealth(agent, user, secret)
                .onSuccess { status ->
                    updateAgentLive(agent.id) {
                        it.copy(
                            checkingHealth = false,
                            health = status,
                            healthError = null,
                            activeRemoteSessionId = it.activeRemoteSessionId.ifBlank {
                                status.discoveredSessions.firstOrNull()?.id.orEmpty()
                            }
                        )
                    }
                }
                .onFailure { e ->
                    updateAgentLive(agent.id) {
                        it.copy(
                            checkingHealth = false,
                            health = null,
                            healthError = e.localizedMessage ?: "Connection failed"
                        )
                    }
                }
        }
    }

    fun createRemoteAgentSession(agent: AgentConfig, title: String) {
        viewModelScope.launch {
            updateAgentLive(agent.id) { it.copy(isRunning = true, healthError = null) }
            val adapter = agentRegistry.adapterFor(AgentType.fromKey(agent.agentType))
            val user = secretVault.getSecret(EncryptedSecretVault.agentUsernameKey(agent.id))
            val secret = secretVault.getSecret(EncryptedSecretVault.agentTokenKey(agent.id))

            adapter.createSession(agent, title, user, secret)
                .onSuccess { remote ->
                    val recordId = repository.saveAgentSession(
                        AgentSessionRecord(
                            agentId = agent.id,
                            agentType = agent.agentType,
                            externalSessionId = remote.id,
                            title = remote.title,
                            status = AgentSessionStatus.ACTIVE.key,
                            lastSummary = "Connected to remote session ${remote.id}"
                        )
                    ).getOrDefault("")
                    updateAgentLive(agent.id) {
                        it.copy(
                            isRunning = false,
                            activeRemoteSessionId = remote.id,
                            activeLocalSessionDocId = recordId,
                            activityLogs = (it.activityLogs + "Created remote session ${remote.id}").takeLast(40)
                        )
                    }
                }
                .onFailure { e ->
                    updateAgentLive(agent.id) {
                        it.copy(
                            isRunning = false,
                            healthError = e.localizedMessage ?: "Failed to create remote session."
                        )
                    }
                }
        }
    }

    fun selectRemoteSession(agentId: String, remoteSessionId: String) {
        updateAgentLive(agentId) { it.copy(activeRemoteSessionId = remoteSessionId) }
    }

    fun dispatchAgentInstruction(agent: AgentConfig, instruction: String) {
        val trimmed = instruction.trim()
        if (trimmed.isBlank()) return
        val live = _uiState.value.agentLiveMap[agent.id] ?: AgentLiveState()
        agentJob?.cancel()
        agentJob = viewModelScope.launch {
            updateAgentLive(agent.id) {
                it.copy(
                    isRunning = true,
                    healthError = null,
                    streamOutput = "",
                    activityLogs = (it.activityLogs + "> $trimmed").takeLast(40)
                )
            }
            val adapter = agentRegistry.adapterFor(AgentType.fromKey(agent.agentType))
            val user = secretVault.getSecret(EncryptedSecretVault.agentUsernameKey(agent.id))
            val secret = secretVault.getSecret(EncryptedSecretVault.agentTokenKey(agent.id))

            var sessionId = live.activeRemoteSessionId
            var localDocId = live.activeLocalSessionDocId
            if (sessionId.isBlank()) {
                val created = adapter.createSession(agent, trimmed.take(48), user, secret)
                if (created.isFailure) {
                    updateAgentLive(agent.id) {
                        it.copy(
                            isRunning = false,
                            healthError = created.exceptionOrNull()?.localizedMessage ?: "Session init failed."
                        )
                    }
                    return@launch
                }
                val remote = created.getOrThrow()
                sessionId = remote.id
                localDocId = repository.saveAgentSession(
                    AgentSessionRecord(
                        agentId = agent.id,
                        agentType = agent.agentType,
                        externalSessionId = sessionId,
                        title = remote.title,
                        status = AgentSessionStatus.ACTIVE.key,
                        lastSummary = "Dispatched: ${trimmed.take(120)}"
                    )
                ).getOrDefault("")
                updateAgentLive(agent.id) {
                    it.copy(activeRemoteSessionId = sessionId, activeLocalSessionDocId = localDocId)
                }
            }

            try {
                var finalResult = ""
                adapter.sendInstruction(agent, sessionId, trimmed, user, secret).collect { event ->
                    when (event) {
                        is AgentStreamEvent.Activity -> {
                            updateAgentLive(agent.id) {
                                it.copy(activityLogs = (it.activityLogs + event.message).takeLast(40))
                            }
                        }
                        is AgentStreamEvent.OutputDelta -> {
                            updateAgentLive(agent.id) { it.copy(streamOutput = event.text) }
                        }
                        is AgentStreamEvent.FileChange -> {
                            updateAgentLive(agent.id) {
                                it.copy(
                                    changedFiles = (it.changedFiles + (event.path to event.summary)).distinct(),
                                    activityLogs = (it.activityLogs + "File: ${event.path} (${event.summary})").takeLast(40)
                                )
                            }
                        }
                        is AgentStreamEvent.Completed -> {
                            finalResult = event.finalText
                            updateAgentLive(agent.id) {
                                it.copy(streamOutput = event.finalText)
                            }
                        }
                    }
                }
                if (localDocId.isNotBlank()) {
                    repository.saveAgentSession(
                        AgentSessionRecord(
                            id = localDocId,
                            agentId = agent.id,
                            agentType = agent.agentType,
                            externalSessionId = sessionId,
                            title = trimmed.take(64),
                            status = AgentSessionStatus.COMPLETED.key,
                            lastSummary = finalResult.take(600)
                        )
                    )
                }
                updateAgentLive(agent.id) { it.copy(isRunning = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (localDocId.isNotBlank()) {
                    repository.saveAgentSession(
                        AgentSessionRecord(
                            id = localDocId,
                            agentId = agent.id,
                            agentType = agent.agentType,
                            externalSessionId = sessionId,
                            title = trimmed.take(64),
                            status = AgentSessionStatus.ERROR.key,
                            lastSummary = (e.localizedMessage ?: "Agent error").take(600)
                        )
                    )
                }
                updateAgentLive(agent.id) {
                    it.copy(
                        isRunning = false,
                        healthError = e.localizedMessage ?: "Agent execution failed."
                    )
                }
            }
        }
    }

    private fun updateAgentLive(agentId: String, transform: (AgentLiveState) -> AgentLiveState) {
        _uiState.update { state ->
            val current = state.agentLiveMap[agentId] ?: AgentLiveState()
            state.copy(agentLiveMap = state.agentLiveMap + (agentId to transform(current)))
        }
    }

    // --- Settings & Encrypted Key Vault ---

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkTheme(enabled) }
    }

    fun saveProviderSettings(
        provider: AiProviderType,
        baseUrl: String,
        customModels: String,
        apiKey: String
    ) {
        viewModelScope.launch {
            preferences.setProviderConfig(provider.id, baseUrl, customModels)
            if (apiKey.isNotBlank()) {
                secretVault.putSecret(EncryptedSecretVault.providerSecretKey(provider.id), apiKey.trim())
            }
            showMessage("Updated ${provider.displayName} configuration.")
        }
    }

    fun clearProviderKey(provider: AiProviderType) {
        secretVault.removeSecret(EncryptedSecretVault.providerSecretKey(provider.id))
        showMessage("Cleared encrypted API key for ${provider.displayName}.")
    }

    fun maskedProviderKey(provider: AiProviderType): String =
        secretVault.maskedPreview(EncryptedSecretVault.providerSecretKey(provider.id))

    private fun parseGeneratedFilesJson(raw: String): List<ProjectFile> {
        val cleaned = stripMarkdownFence(raw)
        val json = JSONObject(cleaned)
        val arr = json.optJSONArray("files") ?: JSONArray()
        val list = mutableListOf<ProjectFile>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val path = item.optString("path").trim()
            val lang = item.optString("language", "plaintext").trim()
            val content = item.optString("content", "")
            if (path.isNotBlank()) {
                list.add(ProjectFile(path = path, language = lang, content = content))
            }
        }
        if (list.isEmpty()) {
            list.add(ProjectFile(path = "output.txt", language = "plaintext", content = raw))
        }
        return list
    }

    private fun stripMarkdownFence(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val lines = trimmed.lines()
        val withoutFirst = if (lines.firstOrNull()?.startsWith("```") == true) lines.drop(1) else lines
        val withoutLast = if (withoutFirst.lastOrNull()?.trim() == "```") withoutFirst.dropLast(1) else withoutFirst
        return withoutLast.joinToString("\n").trim()
    }

    companion object {
        private const val TAG = "StudioViewModel"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
