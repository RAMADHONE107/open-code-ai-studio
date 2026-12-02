package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.ProjectFile
import com.example.model.PromptTemplate
import com.example.model.StudioProject
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ProjectExportHelper {

    fun exportProjectAsZip(
        context: Context,
        project: StudioProject,
        files: List<ProjectFile>
    ): Result<Intent> = runCatching {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.name.lowercase().replace(Regex("[^a-z0-9_\\-]+"), "_").ifBlank { "project" }
        val zipFile = File(exportDir, "$safeName.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            files.forEach { file ->
                val entryName = file.path.trimStart('/').ifBlank { "untitled.txt" }
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(file.content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${project.name} — Open Code Studio Export")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun exportChatAsMarkdown(
        context: Context,
        session: ChatSession,
        messages: List<ChatMessage>
    ): Intent {
        val md = buildString {
            appendLine("# ${session.title}")
            appendLine("- Provider: `${session.providerId}`")
            appendLine("- Model: `${session.modelId}`")
            appendLine("- Temperature: `${session.temperature}` | Top P: `${session.topP}` | Top K: `${session.topK}`")
            if (session.systemInstruction.isNotBlank()) {
                appendLine()
                appendLine("## System Instructions")
                appendLine(session.systemInstruction)
            }
            appendLine()
            appendLine("## Conversation")
            messages.forEach { msg ->
                appendLine()
                appendLine("### ${msg.role.uppercase()}")
                if (!msg.attachmentName.isNullOrBlank()) {
                    appendLine("_Attachment: ${msg.attachmentName}_")
                }
                appendLine(msg.content)
            }
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, session.title)
            putExtra(Intent.EXTRA_TEXT, md)
        }
    }

    fun promptsToJson(prompts: List<PromptTemplate>): String {
        val arr = JSONArray()
        prompts.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("title", p.title)
                    put("category", p.category)
                    put("systemInstruction", p.systemInstruction)
                    put("promptBody", p.promptBody)
                    put("tags", JSONArray(p.tags))
                    put("recommendedModel", p.recommendedModel)
                }
            )
        }
        return arr.toString(2)
    }

    fun parsePromptsJson(rawJson: String): Result<List<PromptTemplate>> = runCatching {
        val trimmed = rawJson.trim()
        val arr = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONArray().put(JSONObject(trimmed))
        val parsed = mutableListOf<PromptTemplate>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
            val tags = (0 until tagsArr.length()).mapNotNull { tagsArr.optString(it).takeIf { s -> s.isNotBlank() } }
            val title = obj.optString("title").trim()
            val body = obj.optString("promptBody").trim()
            if (title.isNotBlank() && body.isNotBlank()) {
                parsed.add(
                    PromptTemplate(
                        title = title,
                        category = obj.optString("category", "Engineering"),
                        systemInstruction = obj.optString("systemInstruction", ""),
                        promptBody = body,
                        tags = tags,
                        recommendedModel = obj.optString("recommendedModel", "gemini-3.8-flash")
                    )
                )
            }
        }
        require(parsed.isNotEmpty()) { "No valid prompts found in JSON." }
        parsed
    }
}
