package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StudioDestination(
    val route: String,
    val label: String,
    val subtitle: String
) {
    PLAYGROUND("playground", "Playground", "Prompt & multi-provider inference"),
    BUILD_STUDIO("build", "Build", "Multi-file app & web studio"),
    AI_AGENTS("agents", "AI Agents", "Control Center & adapters"),
    OPENCODE("opencode", "OpenCode", "Headless coding agent server"),
    HERMES("hermes", "Hermes Agent", "Nous autonomous agent & gateway"),
    PROMPT_LIBRARY("prompts", "Prompt Library", "Reusable templates & instructions"),
    PROJECTS("projects", "Projects", "Saved workspaces & exports"),
    HISTORY("history", "History", "Conversation & run logs"),
    SETTINGS("settings", "Settings", "Providers, vault & preferences")
}

enum class AiProviderType(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val requiresApiKey: Boolean,
    val defaultModels: List<String>,
    val description: String
) {
    GEMINI_AI_LOGIC(
        id = "gemini_ai_logic",
        displayName = "Google Gemini (Built-in)",
        defaultBaseUrl = "firebase://ai-logic",
        requiresApiKey = false,
        defaultModels = listOf(
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-4-argon"
        ),
        description = "Native Gemini 3.x / 4 via Firebase AI Logic & App Check (no API key required)"
    ),
    OPENAI(
        id = "openai",
        displayName = "OpenAI API",
        defaultBaseUrl = "https://api.openai.com/v1",
        requiresApiKey = true,
        defaultModels = listOf("gpt-4o", "gpt-4.1", "o3-mini", "gpt-4o-mini"),
        description = "Official OpenAI Chat Completions streaming SSE endpoint"
    ),
    ANTHROPIC(
        id = "anthropic",
        displayName = "Anthropic API",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        requiresApiKey = true,
        defaultModels = listOf("claude-sonnet-4-20250514", "claude-3-7-sonnet-latest", "claude-3-5-haiku-latest"),
        description = "Anthropic Messages API v2023-06-01 with SSE streaming"
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        requiresApiKey = true,
        defaultModels = listOf("anthropic/claude-sonnet-4", "openai/gpt-4o", "deepseek/deepseek-r1", "qwen/qwen-2.5-coder-32b-instruct"),
        description = "Unified open-model router across 200+ open & frontier models"
    ),
    OLLAMA(
        id = "ollama",
        displayName = "Ollama (Local)",
        defaultBaseUrl = "http://10.0.2.2:11434",
        requiresApiKey = false,
        defaultModels = listOf("qwen2.5-coder:14b", "llama3.3", "deepseek-r1:8b", "codellama"),
        description = "Local Ollama server (/api/chat NDJSON stream + model discovery)"
    ),
    LM_STUDIO(
        id = "lm_studio",
        displayName = "LM Studio (Local)",
        defaultBaseUrl = "http://10.0.2.2:1234/v1",
        requiresApiKey = false,
        defaultModels = listOf("local-model", "qwen2.5-coder-7b-instruct", "deepseek-coder-v2"),
        description = "Local LM Studio OpenAI-compatible server"
    ),
    CUSTOM_OPENAI(
        id = "custom_openai",
        displayName = "Custom OpenAI Endpoint",
        defaultBaseUrl = "http://10.0.2.2:8080/v1",
        requiresApiKey = false,
        defaultModels = listOf("default-model"),
        description = "vLLM, llama.cpp, LiteLLM, or any OpenAI-compatible server"
    );

    companion object {
        fun fromId(id: String): AiProviderType =
            entries.firstOrNull { it.id == id } ?: GEMINI_AI_LOGIC
    }
}

enum class SafetyPreset(val key: String, val label: String) {
    BLOCK_NONE("BLOCK_NONE", "Off (Permissive)"),
    BLOCK_ONLY_HIGH("BLOCK_ONLY_HIGH", "Block High Only"),
    BLOCK_MEDIUM_AND_ABOVE("BLOCK_MEDIUM_AND_ABOVE", "Standard (Medium+)"),
    BLOCK_LOW_AND_ABOVE("BLOCK_LOW_AND_ABOVE", "Strict (Low+)");

    companion object {
        fun fromKey(key: String): SafetyPreset =
            entries.firstOrNull { it.key == key } ?: BLOCK_MEDIUM_AND_ABOVE
    }
}

enum class AgentType(val key: String, val displayName: String, val defaultPort: Int) {
    OPENCODE("OPENCODE", "OpenCode Server", 4096),
    HERMES("HERMES", "Hermes Agent", 8000),
    CUSTOM_HTTP("CUSTOM_HTTP", "Custom HTTP Agent", 8080);

    companion object {
        fun fromKey(key: String): AgentType =
            entries.firstOrNull { it.key == key } ?: CUSTOM_HTTP
    }
}

enum class AgentAuthMode(val key: String, val label: String) {
    NONE("NONE", "No Auth"),
    BEARER("BEARER", "Bearer Token"),
    BASIC("BASIC", "HTTP Basic Auth");

    companion object {
        fun fromKey(key: String): AgentAuthMode =
            entries.firstOrNull { it.key == key } ?: NONE
    }
}

enum class AgentSessionStatus(val key: String, val label: String) {
    ACTIVE("ACTIVE", "Running"),
    IDLE("IDLE", "Idle"),
    COMPLETED("COMPLETED", "Completed"),
    ERROR("ERROR", "Error");

    companion object {
        fun fromKey(key: String): AgentSessionStatus =
            entries.firstOrNull { it.key == key } ?: IDLE
    }
}

@Keep
@IgnoreExtraProperties
data class ChatSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Untitled Prompt",
    val providerId: String = AiProviderType.GEMINI_AI_LOGIC.id,
    val modelId: String = "gemini-3.8-flash",
    val systemInstruction: String = "",
    val temperature: Double = 0.7,
    val topP: Double = 0.95,
    val topK: Long = 40L,
    val maxOutputTokens: Long = 4096L,
    val jsonMode: Boolean = false,
    val functionCallingEnabled: Boolean = false,
    val safetyLevel: String = SafetyPreset.BLOCK_MEDIUM_AND_ABOVE.key,
    val messageCount: Long = 0L,
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val attachmentName: String? = null,
    val attachmentType: String? = null,
    val tokenEstimate: Long = 0L,
    val latencyMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PromptTemplate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = "Engineering",
    val systemInstruction: String = "",
    val promptBody: String = "",
    val tags: List<String> = emptyList(),
    val recommendedModel: String = "gemini-3.8-flash",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudioProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val description: String = "",
    val framework: String = "HTML / Tailwind",
    val entryFile: String = "index.html",
    val fileCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProjectFile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val path: String = "",
    val language: String = "plaintext",
    val content: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val agentType: String = AgentType.OPENCODE.key,
    val endpointUrl: String = "http://10.0.2.2:4096",
    val workspacePath: String = "",
    val modelOverride: String = "",
    val authMode: String = AgentAuthMode.NONE.key,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentSessionRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentId: String = "",
    val agentType: String = AgentType.OPENCODE.key,
    val externalSessionId: String = "",
    val title: String = "",
    val status: String = AgentSessionStatus.IDLE.key,
    val lastSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PendingAttachment(
    val name: String,
    val mimeType: String,
    val textContent: String? = null,
    val imageBytes: ByteArray? = null,
    val sizeBytes: Long = 0L
)

data class PlaygroundParameters(
    val provider: AiProviderType = AiProviderType.GEMINI_AI_LOGIC,
    val modelId: String = "gemini-3.8-flash",
    val systemInstruction: String = "You are Open Code Studio, a precise senior software architect and AI engineering assistant. Provide clean, production-grade code and concise explanations.",
    val temperature: Float = 0.7f,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val maxOutputTokens: Int = 4096,
    val jsonMode: Boolean = false,
    val structuredSchemaJson: String = """{"type":"object","properties":{"summary":{"type":"string"},"steps":{"type":"array","items":{"type":"string"}}}}""",
    val functionCallingEnabled: Boolean = false,
    val safetyPreset: SafetyPreset = SafetyPreset.BLOCK_MEDIUM_AND_ABOVE
)
