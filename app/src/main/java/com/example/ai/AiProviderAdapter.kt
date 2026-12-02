package com.example.ai

import android.graphics.BitmapFactory
import android.util.Log
import com.example.model.AiProviderType
import com.example.model.ChatMessage
import com.example.model.PendingAttachment
import com.example.model.PlaygroundParameters
import com.example.model.SafetyPreset
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.HarmBlockThreshold
import com.google.firebase.ai.type.HarmCategory
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface AiStreamEvent {
    data class Delta(val text: String) : AiStreamEvent
    data class Completed(
        val fullText: String,
        val latencyMs: Long,
        val tokenEstimate: Long
    ) : AiStreamEvent
}

class AiProviderRouter(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    fun streamChat(
        params: PlaygroundParameters,
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: PendingAttachment?,
        baseUrl: String,
        apiKey: String
    ): Flow<AiStreamEvent> = when (params.provider) {
        AiProviderType.GEMINI_AI_LOGIC -> streamGeminiAiLogic(params, history, userPrompt, attachment)
        AiProviderType.ANTHROPIC -> streamAnthropic(params, history, userPrompt, attachment, baseUrl, apiKey)
        AiProviderType.OLLAMA -> streamOllama(params, history, userPrompt, attachment, baseUrl)
        AiProviderType.OPENAI,
        AiProviderType.OPENROUTER,
        AiProviderType.LM_STUDIO,
        AiProviderType.CUSTOM_OPENAI -> streamOpenAiCompatible(
            params, history, userPrompt, attachment, baseUrl, apiKey
        )
    }

    suspend fun fetchModels(
        provider: AiProviderType,
        baseUrl: String,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (provider == AiProviderType.GEMINI_AI_LOGIC) {
            return@withContext Result.success(provider.defaultModels)
        }
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Endpoint URL is blank."))
        }
        if (provider.requiresApiKey && apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("${provider.displayName} API key is not configured."))
        }

        try {
            val url = when (provider) {
                AiProviderType.OLLAMA -> "$cleanBase/api/tags"
                AiProviderType.ANTHROPIC -> "$cleanBase/models"
                else -> if (cleanBase.endsWith("/v1")) "$cleanBase/models" else "$cleanBase/v1/models"
            }
            val reqBuilder = Request.Builder().url(url).get()
            if (provider == AiProviderType.ANTHROPIC) {
                reqBuilder.addHeader("x-api-key", apiKey)
                reqBuilder.addHeader("anthropic-version", "2023-06-01")
            } else if (apiKey.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $apiKey")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("HTTP ${response.code}: ${body.take(240)}")
                    )
                }
                val json = JSONObject(body)
                val models = mutableListOf<String>()
                if (provider == AiProviderType.OLLAMA) {
                    val arr = json.optJSONArray("models") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val name = arr.optJSONObject(i)?.optString("name").orEmpty()
                        if (name.isNotBlank()) models.add(name)
                    }
                } else {
                    val arr = json.optJSONArray("data") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) models.add(id)
                    }
                }
                Result.success(if (models.isNotEmpty()) models.distinct() else provider.defaultModels)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun streamGeminiAiLogic(
        params: PlaygroundParameters,
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: PendingAttachment?
    ): Flow<AiStreamEvent> = flow {
        val startMs = System.currentTimeMillis()
        val threshold = when (params.safetyPreset) {
            SafetyPreset.BLOCK_NONE -> HarmBlockThreshold.NONE
            SafetyPreset.BLOCK_ONLY_HIGH -> HarmBlockThreshold.ONLY_HIGH
            SafetyPreset.BLOCK_MEDIUM_AND_ABOVE -> HarmBlockThreshold.MEDIUM_AND_ABOVE
            SafetyPreset.BLOCK_LOW_AND_ABOVE -> HarmBlockThreshold.LOW_AND_ABOVE
        }
        val safetySettings = listOf(
            SafetySetting(HarmCategory.HARASSMENT, threshold),
            SafetySetting(HarmCategory.HATE_SPEECH, threshold),
            SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, threshold),
            SafetySetting(HarmCategory.DANGEROUS_CONTENT, threshold)
        )
        val systemText = buildString {
            if (params.systemInstruction.isNotBlank()) append(params.systemInstruction.trim())
            if (params.jsonMode) {
                if (isNotEmpty()) append("\n\n")
                append("Respond strictly with valid JSON matching this schema hint: ${params.structuredSchemaJson}")
            }
            if (params.functionCallingEnabled) {
                if (isNotEmpty()) append("\n\n")
                append("When suggesting executable tool calls or API integrations, structure proposed tool payloads cleanly in JSON blocks.")
            }
        }
        val config = generationConfig {
            temperature = params.temperature.coerceIn(0f, 2f)
            topP = params.topP.coerceIn(0f, 1f)
            topK = params.topK.coerceIn(1, 100)
            maxOutputTokens = params.maxOutputTokens.coerceIn(64, 65536)
            if (params.jsonMode) {
                responseMimeType = "application/json"
            }
        }
        val model = Firebase.ai.generativeModel(
            modelName = params.modelId.ifBlank { "gemini-3.8-flash" },
            generationConfig = config,
            safetySettings = safetySettings,
            systemInstruction = if (systemText.isNotBlank()) content { text(systemText) } else null
        )

        val chatHistory: List<Content> = history
            .filter { it.role == "user" || it.role == "model" }
            .takeLast(20)
            .map { msg ->
                content(role = msg.role) {
                    text(msg.content)
                }
            }

        val currentTurnContent = content("user") {
            val imageBytes = attachment?.imageBytes
            if (imageBytes != null && imageBytes.isNotEmpty()) {
                val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                if (bitmap != null) {
                    image(bitmap)
                }
            }
            val combinedPrompt = buildString {
                if (!attachment?.textContent.isNullOrBlank()) {
                    append("[Attached file: ${attachment?.name}]\n")
                    append(attachment?.textContent?.take(24000))
                    append("\n\n")
                }
                append(userPrompt)
            }
            text(combinedPrompt)
        }

        val fullBuffer = StringBuilder()
        try {
            withTimeout(60_000L) {
                val stream = if (chatHistory.isEmpty()) {
                    model.generateContentStream(currentTurnContent)
                } else {
                    model.startChat(history = chatHistory).sendMessageStream(currentTurnContent)
                }
                stream.collect { chunk ->
                    val chunkText = chunk.text.orEmpty()
                    if (chunkText.isNotEmpty()) {
                        fullBuffer.append(chunkText)
                        emit(AiStreamEvent.Delta(fullBuffer.toString()))
                    }
                }
            }
            val finalOutput = fullBuffer.toString()
            if (finalOutput.isBlank()) {
                throw IllegalStateException("Model returned an empty response.")
            }
            val elapsed = System.currentTimeMillis() - startMs
            emit(
                AiStreamEvent.Completed(
                    fullText = finalOutput,
                    latencyMs = elapsed,
                    tokenEstimate = (finalOutput.length / 4L).coerceAtLeast(1L)
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI Logic stream timed out", e)
            throw IOException("Gemini inference timed out after 60 seconds. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        }
    }

    private fun streamOpenAiCompatible(
        params: PlaygroundParameters,
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: PendingAttachment?,
        baseUrl: String,
        apiKey: String
    ): Flow<AiStreamEvent> = flow {
        val startMs = System.currentTimeMillis()
        if (params.provider.requiresApiKey && apiKey.isBlank()) {
            throw IllegalStateException("${params.provider.displayName} API key is required. Configure it in Settings -> Encrypted Key Vault.")
        }
        val cleanBase = baseUrl.trim().trimEnd('/')
        val endpoint = if (cleanBase.endsWith("/chat/completions")) {
            cleanBase
        } else if (cleanBase.endsWith("/v1")) {
            "$cleanBase/chat/completions"
        } else {
            "$cleanBase/v1/chat/completions"
        }

        val messagesArr = JSONArray()
        if (params.systemInstruction.isNotBlank()) {
            messagesArr.put(JSONObject().put("role", "system").put("content", params.systemInstruction))
        }
        history.takeLast(20).forEach { msg ->
            val role = if (msg.role == "model") "assistant" else msg.role
            messagesArr.put(JSONObject().put("role", role).put("content", msg.content))
        }
        val finalPrompt = buildUserPromptWithAttachment(userPrompt, attachment)
        messagesArr.put(JSONObject().put("role", "user").put("content", finalPrompt))

        val payload = JSONObject().apply {
            put("model", params.modelId.ifBlank { params.provider.defaultModels.first() })
            put("messages", messagesArr)
            put("temperature", params.temperature.toDouble())
            put("top_p", params.topP.toDouble())
            put("max_tokens", params.maxOutputTokens)
            put("stream", true)
            if (params.jsonMode) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Accept", "text/event-stream")
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }
        if (params.provider == AiProviderType.OPENROUTER) {
            reqBuilder.addHeader("HTTP-Referer", "https://opencodestudio.org")
            reqBuilder.addHeader("X-Title", "Open Code Studio")
        }

        val fullBuffer = StringBuilder()
        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw IOException("${params.provider.displayName} HTTP ${response.code}: ${errBody.take(280)}")
            }
            val source = response.body?.source() ?: throw IOException("Empty response stream.")
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]" || data.isBlank()) continue
                val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val choices = obj.optJSONArray("choices") ?: continue
                if (choices.length() == 0) continue
                val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: continue
                val content = delta.optString("content", "")
                if (content.isNotEmpty()) {
                    fullBuffer.append(content)
                    emit(AiStreamEvent.Delta(fullBuffer.toString()))
                }
            }
        }
        val text = fullBuffer.toString()
        if (text.isBlank()) throw IOException("${params.provider.displayName} returned an empty stream.")
        emit(
            AiStreamEvent.Completed(
                fullText = text,
                latencyMs = System.currentTimeMillis() - startMs,
                tokenEstimate = (text.length / 4L).coerceAtLeast(1L)
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun streamAnthropic(
        params: PlaygroundParameters,
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: PendingAttachment?,
        baseUrl: String,
        apiKey: String
    ): Flow<AiStreamEvent> = flow {
        val startMs = System.currentTimeMillis()
        if (apiKey.isBlank()) {
            throw IllegalStateException("Anthropic API key is required. Configure it in Settings -> Encrypted Key Vault.")
        }
        val cleanBase = baseUrl.trim().trimEnd('/')
        val endpoint = if (cleanBase.endsWith("/messages")) cleanBase else "$cleanBase/messages"

        val messagesArr = JSONArray()
        history.takeLast(20).forEach { msg ->
            val role = if (msg.role == "model") "assistant" else "user"
            messagesArr.put(JSONObject().put("role", role).put("content", msg.content))
        }
        messagesArr.put(JSONObject().put("role", "user").put("content", buildUserPromptWithAttachment(userPrompt, attachment)))

        val payload = JSONObject().apply {
            put("model", params.modelId.ifBlank { AiProviderType.ANTHROPIC.defaultModels.first() })
            put("max_tokens", params.maxOutputTokens.coerceAtLeast(256))
            put("temperature", params.temperature.toDouble().coerceIn(0.0, 1.0))
            put("top_p", params.topP.toDouble())
            put("top_k", params.topK)
            put("stream", true)
            if (params.systemInstruction.isNotBlank()) {
                put("system", params.systemInstruction)
            }
            put("messages", messagesArr)
        }

        val request = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Accept", "text/event-stream")
            .build()

        val fullBuffer = StringBuilder()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw IOException("Anthropic HTTP ${response.code}: ${errBody.take(280)}")
            }
            val source = response.body?.source() ?: throw IOException("Empty Anthropic stream.")
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data.isBlank()) continue
                val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                if (obj.optString("type") == "content_block_delta") {
                    val deltaText = obj.optJSONObject("delta")?.optString("text").orEmpty()
                    if (deltaText.isNotEmpty()) {
                        fullBuffer.append(deltaText)
                        emit(AiStreamEvent.Delta(fullBuffer.toString()))
                    }
                }
            }
        }
        val text = fullBuffer.toString()
        if (text.isBlank()) throw IOException("Anthropic returned an empty stream.")
        emit(
            AiStreamEvent.Completed(
                fullText = text,
                latencyMs = System.currentTimeMillis() - startMs,
                tokenEstimate = (text.length / 4L).coerceAtLeast(1L)
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun streamOllama(
        params: PlaygroundParameters,
        history: List<ChatMessage>,
        userPrompt: String,
        attachment: PendingAttachment?,
        baseUrl: String
    ): Flow<AiStreamEvent> = flow {
        val startMs = System.currentTimeMillis()
        val cleanBase = baseUrl.trim().trimEnd('/')
        val endpoint = if (cleanBase.endsWith("/api/chat")) cleanBase else "$cleanBase/api/chat"

        val messagesArr = JSONArray()
        if (params.systemInstruction.isNotBlank()) {
            messagesArr.put(JSONObject().put("role", "system").put("content", params.systemInstruction))
        }
        history.takeLast(20).forEach { msg ->
            val role = if (msg.role == "model") "assistant" else msg.role
            messagesArr.put(JSONObject().put("role", role).put("content", msg.content))
        }
        messagesArr.put(JSONObject().put("role", "user").put("content", buildUserPromptWithAttachment(userPrompt, attachment)))

        val options = JSONObject().apply {
            put("temperature", params.temperature.toDouble())
            put("top_p", params.topP.toDouble())
            put("top_k", params.topK)
            put("num_predict", params.maxOutputTokens)
        }
        val payload = JSONObject().apply {
            put("model", params.modelId.ifBlank { AiProviderType.OLLAMA.defaultModels.first() })
            put("messages", messagesArr)
            put("stream", true)
            put("options", options)
            if (params.jsonMode) put("format", "json")
        }

        val request = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val fullBuffer = StringBuilder()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw IOException("Ollama HTTP ${response.code}: ${errBody.take(280)}")
            }
            val source = response.body?.source() ?: throw IOException("Empty Ollama stream.")
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (line.isBlank()) continue
                val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                val chunkText = obj.optJSONObject("message")?.optString("content").orEmpty()
                if (chunkText.isNotEmpty()) {
                    fullBuffer.append(chunkText)
                    emit(AiStreamEvent.Delta(fullBuffer.toString()))
                }
                if (obj.optBoolean("done", false)) break
            }
        }
        val text = fullBuffer.toString()
        if (text.isBlank()) throw IOException("Ollama returned an empty response.")
        emit(
            AiStreamEvent.Completed(
                fullText = text,
                latencyMs = System.currentTimeMillis() - startMs,
                tokenEstimate = (text.length / 4L).coerceAtLeast(1L)
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun buildUserPromptWithAttachment(
        prompt: String,
        attachment: PendingAttachment?
    ): String = buildString {
        if (attachment != null) {
            append("[Attachment: ${attachment.name} (${attachment.mimeType})]\n")
            if (!attachment.textContent.isNullOrBlank()) {
                append(attachment.textContent.take(24000))
                append("\n\n")
            } else if (attachment.imageBytes != null) {
                append("[Image attached (${attachment.sizeBytes} bytes)]\n\n")
            }
        }
        append(prompt)
    }

    companion object {
        private const val TAG = "AiProviderRouter"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
