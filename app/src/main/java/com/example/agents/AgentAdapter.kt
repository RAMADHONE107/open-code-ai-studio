package com.example.agents

import com.example.model.AgentAuthMode
import com.example.model.AgentConfig
import com.example.model.AgentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AgentHealthStatus(
    val online: Boolean,
    val statusLabel: String,
    val serverDetails: String,
    val discoveredSessions: List<RemoteAgentSession> = emptyList(),
    val discoveredModels: List<String> = emptyList()
)

data class RemoteAgentSession(
    val id: String,
    val title: String,
    val status: String
)

sealed interface AgentStreamEvent {
    data class Activity(val message: String) : AgentStreamEvent
    data class OutputDelta(val text: String) : AgentStreamEvent
    data class FileChange(val path: String, val summary: String) : AgentStreamEvent
    data class Completed(val finalText: String) : AgentStreamEvent
}

interface ExternalAgentAdapter {
    suspend fun checkHealth(config: AgentConfig, username: String, secret: String): Result<AgentHealthStatus>
    suspend fun createSession(config: AgentConfig, title: String, username: String, secret: String): Result<RemoteAgentSession>
    fun sendInstruction(
        config: AgentConfig,
        sessionId: String,
        instruction: String,
        username: String,
        secret: String
    ): Flow<AgentStreamEvent>
}

class AgentAdapterRegistry(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val openCodeAdapter = OpenCodeServerAdapter(httpClient)
    private val hermesAdapter = HermesAgentServerAdapter(httpClient)
    private val customHttpAdapter = CustomHttpAgentAdapter(httpClient)

    fun adapterFor(agentType: AgentType): ExternalAgentAdapter = when (agentType) {
        AgentType.OPENCODE -> openCodeAdapter
        AgentType.HERMES -> hermesAdapter
        AgentType.CUSTOM_HTTP -> customHttpAdapter
    }
}

internal fun Request.Builder.applyAgentAuth(
    config: AgentConfig,
    username: String,
    secret: String
): Request.Builder {
    when (AgentAuthMode.fromKey(config.authMode)) {
        AgentAuthMode.BASIC -> {
            if (secret.isNotBlank()) {
                val user = username.ifBlank { "opencode" }
                addHeader("Authorization", Credentials.basic(user, secret))
            }
        }
        AgentAuthMode.BEARER -> {
            if (secret.isNotBlank()) {
                addHeader("Authorization", "Bearer $secret")
            }
        }
        AgentAuthMode.NONE -> Unit
    }
    return this
}

/**
 * Official OpenCode headless HTTP Server adapter (`opencode serve --port 4096`).
 * Uses OpenCode REST endpoints:
 * - GET /session/status & GET /session
 * - POST /session
 * - POST /session/:sessionID/message
 */
class OpenCodeServerAdapter(
    private val httpClient: OkHttpClient
) : ExternalAgentAdapter {

    override suspend fun checkHealth(
        config: AgentConfig,
        username: String,
        secret: String
    ): Result<AgentHealthStatus> = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        if (base.isBlank()) return@withContext Result.failure(IllegalArgumentException("OpenCode URL is empty."))
        try {
            val statusReq = Request.Builder()
                .url("$base/session/status")
                .get()
                .applyAgentAuth(config, username, secret)
                .build()

            val statusSummary = httpClient.newCall(statusReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("OpenCode HTTP ${resp.code}: ${body.take(200)}")
                    )
                }
                body.ifBlank { "Connected" }
            }

            val sessionsReq = Request.Builder()
                .url("$base/session")
                .get()
                .applyAgentAuth(config, username, secret)
                .build()
            val remoteSessions = mutableListOf<RemoteAgentSession>()
            httpClient.newCall(sessionsReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val arr = runCatching { JSONArray(body) }.getOrNull()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val id = item.optString("id")
                            val title = item.optString("title").ifBlank { item.optString("slug", id) }
                            if (id.isNotBlank()) {
                                remoteSessions.add(RemoteAgentSession(id = id, title = title, status = "ACTIVE"))
                            }
                        }
                    }
                }
            }

            Result.success(
                AgentHealthStatus(
                    online = true,
                    statusLabel = "Connected (OpenCode Server)",
                    serverDetails = statusSummary.take(220),
                    discoveredSessions = remoteSessions
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IOException("OpenCode server unreachable at $base: ${e.message}", e))
        }
    }

    override suspend fun createSession(
        config: AgentConfig,
        title: String,
        username: String,
        secret: String
    ): Result<RemoteAgentSession> = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        try {
            val payload = JSONObject().put("title", title.ifBlank { "open-code-studio-session" })
            val req = Request.Builder()
                .url("$base/session")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .applyAgentAuth(config, username, secret)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IOException("POST /session HTTP ${resp.code}: ${body.take(220)}"))
                }
                val json = JSONObject(body)
                val id = json.optString("id")
                val resolvedTitle = json.optString("title").ifBlank { json.optString("slug", title) }
                if (id.isBlank()) {
                    return@withContext Result.failure(IOException("OpenCode server did not return a session ID."))
                }
                Result.success(RemoteAgentSession(id = id, title = resolvedTitle, status = "ACTIVE"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun sendInstruction(
        config: AgentConfig,
        sessionId: String,
        instruction: String,
        username: String,
        secret: String
    ): Flow<AgentStreamEvent> = flow {
        val base = config.endpointUrl.trim().trimEnd('/')
        emit(AgentStreamEvent.Activity("Dispatching instruction to OpenCode session $sessionId..."))

        val payload = JSONObject().apply {
            put("text", instruction)
            if (config.modelOverride.contains("/")) {
                val parts = config.modelOverride.split("/", limit = 2)
                put(
                    "model",
                    JSONObject()
                        .put("providerID", parts[0])
                        .put("modelID", parts[1])
                )
            }
        }
        val req = Request.Builder()
            .url("$base/session/$sessionId/message")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .applyAgentAuth(config, username, secret)
            .build()

        val outputBuilder = StringBuilder()
        httpClient.newCall(req).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("OpenCode message HTTP ${resp.code}: ${rawBody.take(280)}")
            }
            val parsed = parseOpenCodeResponse(rawBody)
            parsed.fileChanges.forEach { (path, summary) ->
                emit(AgentStreamEvent.FileChange(path, summary))
            }
            outputBuilder.append(parsed.text)
            emit(AgentStreamEvent.OutputDelta(outputBuilder.toString()))
        }
        emit(AgentStreamEvent.Completed(outputBuilder.toString()))
    }.flowOn(Dispatchers.IO)

    private data class ParsedOpenCodeResult(
        val text: String,
        val fileChanges: List<Pair<String, String>>
    )

    private fun parseOpenCodeResponse(raw: String): ParsedOpenCodeResult {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ParsedOpenCodeResult("Task completed with no text output.", emptyList())
        return try {
            val json = JSONObject(trimmed)
            val changes = mutableListOf<Pair<String, String>>()
            val parts = json.optJSONArray("parts")
            val buffer = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    when (part.optString("type")) {
                        "text" -> buffer.append(part.optString("text")).append("\n")
                        "tool", "tool-invocation", "tool_result" -> {
                            val toolName = part.optString("tool", part.optString("name", "tool"))
                            val path = part.optJSONObject("state")?.optJSONObject("input")?.optString("filePath")
                                ?: part.optString("path")
                            if (path.isNotBlank()) {
                                changes.add(path to "Modified via $toolName")
                            }
                        }
                    }
                }
            }
            val textOut = buffer.toString().trim().ifBlank {
                json.optString("text").ifBlank { json.optString("content").ifBlank { trimmed } }
            }
            ParsedOpenCodeResult(textOut, changes)
        } catch (_: Exception) {
            ParsedOpenCodeResult(trimmed, emptyList())
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * Nous Research Hermes Agent API Server adapter (`NousResearch/hermes-agent`).
 * Uses Hermes aiohttp API server endpoints:
 * - GET /health, GET /v1/models, GET /v1/capabilities, GET /api/sessions
 * - POST /v1/chat/completions (streaming SSE)
 */
class HermesAgentServerAdapter(
    private val httpClient: OkHttpClient
) : ExternalAgentAdapter {

    override suspend fun checkHealth(
        config: AgentConfig,
        username: String,
        secret: String
    ): Result<AgentHealthStatus> = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        if (base.isBlank()) return@withContext Result.failure(IllegalArgumentException("Hermes API URL is empty."))
        try {
            val healthReq = Request.Builder()
                .url("$base/health")
                .get()
                .applyAgentAuth(config, username, secret)
                .build()
            val healthBody = httpClient.newCall(healthReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("Hermes /health HTTP ${resp.code}: ${body.take(200)}")
                    )
                }
                body.ifBlank { "OK" }
            }

            val sessions = mutableListOf<RemoteAgentSession>()
            val sessionsReq = Request.Builder()
                .url("$base/api/sessions")
                .get()
                .applyAgentAuth(config, username, secret)
                .build()
            runCatching {
                httpClient.newCall(sessionsReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val arr = runCatching { JSONObject(body).optJSONArray("sessions") }.getOrNull()
                            ?: runCatching { JSONArray(body) }.getOrNull()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                val id = item.optString("id", item.optString("session_id"))
                                val title = item.optString("title", id)
                                if (id.isNotBlank()) {
                                    sessions.add(RemoteAgentSession(id = id, title = title, status = "ACTIVE"))
                                }
                            }
                        }
                    }
                }
            }

            val models = mutableListOf<String>()
            val modelsReq = Request.Builder()
                .url("$base/v1/models")
                .get()
                .applyAgentAuth(config, username, secret)
                .build()
            runCatching {
                httpClient.newCall(modelsReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                                if (id.isNotBlank()) models.add(id)
                            }
                        }
                    }
                }
            }

            Result.success(
                AgentHealthStatus(
                    online = true,
                    statusLabel = "Connected (Hermes API Server)",
                    serverDetails = healthBody.take(220),
                    discoveredSessions = sessions,
                    discoveredModels = models
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IOException("Hermes Agent unreachable at $base: ${e.message}", e))
        }
    }

    override suspend fun createSession(
        config: AgentConfig,
        title: String,
        username: String,
        secret: String
    ): Result<RemoteAgentSession> = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        try {
            // Hermes tracks sessions by thread/session_id via OpenAI-compatible responses or /v1/runs
            val sessionId = "hermes_${System.currentTimeMillis()}"
            val health = checkHealth(config, username, secret)
            if (health.isFailure) {
                return@withContext Result.failure(health.exceptionOrNull() ?: IOException("Hermes server offline"))
            }
            Result.success(
                RemoteAgentSession(
                    id = sessionId,
                    title = title.ifBlank { "Hermes Autonomous Thread" },
                    status = "ACTIVE"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun sendInstruction(
        config: AgentConfig,
        sessionId: String,
        instruction: String,
        username: String,
        secret: String
    ): Flow<AgentStreamEvent> = flow {
        val base = config.endpointUrl.trim().trimEnd('/')
        emit(AgentStreamEvent.Activity("Routing autonomous task to Hermes thread $sessionId..."))

        val payload = JSONObject().apply {
            put("model", config.modelOverride.ifBlank { "hermes-agent" })
            put("stream", true)
            put("user", sessionId)
            put(
                "messages",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("content", instruction)
                )
            )
        }

        val req = Request.Builder()
            .url("$base/v1/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Accept", "text/event-stream")
            .addHeader("X-Hermes-Session-Id", sessionId)
            .applyAgentAuth(config, username, secret)
            .build()

        val fullBuffer = StringBuilder()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IOException("Hermes /v1/chat/completions HTTP ${resp.code}: ${errBody.take(280)}")
            }
            val source = resp.body?.source() ?: throw IOException("Empty Hermes response stream.")
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]" || data.isBlank()) continue
                val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val choices = obj.optJSONArray("choices") ?: continue
                if (choices.length() == 0) continue
                val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: continue
                val text = delta.optString("content", "")
                if (text.isNotEmpty()) {
                    fullBuffer.append(text)
                    emit(AgentStreamEvent.OutputDelta(fullBuffer.toString()))
                }
            }
        }
        val finalOut = fullBuffer.toString()
        if (finalOut.isBlank()) throw IOException("Hermes Agent returned an empty response.")
        emit(AgentStreamEvent.Completed(finalOut))
    }.flowOn(Dispatchers.IO)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

class CustomHttpAgentAdapter(
    private val httpClient: OkHttpClient
) : ExternalAgentAdapter {
    override suspend fun checkHealth(
        config: AgentConfig,
        username: String,
        secret: String
    ): Result<AgentHealthStatus> = withContext(Dispatchers.IO) {
        val base = config.endpointUrl.trim().trimEnd('/')
        try {
            val req = Request.Builder()
                .url("$base/health")
                .get()
                .applyAgentAuth(config, username, secret)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IOException("Custom Agent HTTP ${resp.code}: ${body.take(200)}"))
                }
                Result.success(
                    AgentHealthStatus(
                        online = true,
                        statusLabel = "Connected (Custom HTTP Adapter)",
                        serverDetails = body.ifBlank { "HTTP ${resp.code}" }.take(220)
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IOException("Custom agent unreachable at $base: ${e.message}", e))
        }
    }

    override suspend fun createSession(
        config: AgentConfig,
        title: String,
        username: String,
        secret: String
    ): Result<RemoteAgentSession> {
        val health = checkHealth(config, username, secret)
        if (health.isFailure) return Result.failure(health.exceptionOrNull() ?: IOException("Offline"))
        return Result.success(
            RemoteAgentSession(
                id = "custom_${System.currentTimeMillis()}",
                title = title.ifBlank { "Custom Agent Run" },
                status = "ACTIVE"
            )
        )
    }

    override fun sendInstruction(
        config: AgentConfig,
        sessionId: String,
        instruction: String,
        username: String,
        secret: String
    ): Flow<AgentStreamEvent> = HermesAgentServerAdapter(httpClient)
        .sendInstruction(config, sessionId, instruction, username, secret)
}
