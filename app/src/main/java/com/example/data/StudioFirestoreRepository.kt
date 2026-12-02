package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.AgentConfig
import com.example.model.AgentSessionRecord
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.PlaygroundParameters
import com.example.model.ProjectFile
import com.example.model.PromptTemplate
import com.example.model.StudioProject
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StudioFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing workspace data.")
    }

    private fun <T> observeCollection(
        userId: String,
        path: String,
        query: Query,
        mapper: (List<DocumentSnapshot>) -> List<T>
    ): Flow<List<T>> = flow {
        val currentUid = requireUserId()
        check(currentUid == userId) { "Authenticated user mismatch for workspace observation." }
        emitAll(
            query.snapshots()
                .map { snapshot -> mapper(snapshot.documents) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // --- Chat Sessions & Messages ---

    fun observeChats(userId: String): Flow<List<ChatSession>> {
        val path = "users/$userId/chats"
        val query = db.collection("users").document(userId).collection("chats")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(ChatSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    fun observeMessages(userId: String, chatId: String): Flow<List<ChatMessage>> {
        val path = "users/$userId/chats/$chatId/messages"
        val query = db.collection("users").document(userId).collection("chats")
            .document(chatId).collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    suspend fun createChatSession(
        title: String,
        params: PlaygroundParameters
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().ifBlank { "Untitled Prompt" }.take(120)
            val docRef = db.collection("users").document(uid).collection("chats").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "providerId" to params.provider.id.take(64),
                "modelId" to params.modelId.trim().ifBlank { params.provider.defaultModels.first() }.take(120),
                "systemInstruction" to params.systemInstruction.take(8000),
                "temperature" to params.temperature.toDouble().coerceIn(0.0, 2.0),
                "topP" to params.topP.toDouble().coerceIn(0.0, 1.0),
                "topK" to params.topK.toLong().coerceIn(1L, 100L),
                "maxOutputTokens" to params.maxOutputTokens.toLong().coerceIn(64L, 65536L),
                "jsonMode" to params.jsonMode,
                "functionCallingEnabled" to params.functionCallingEnabled,
                "safetyLevel" to params.safetyPreset.key,
                "messageCount" to 0L,
                "lastMessagePreview" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChatConfig(
        chatId: String,
        title: String,
        params: PlaygroundParameters,
        messageCount: Long,
        lastPreview: String
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats/$chatId"
        return try {
            val uid = requireUserId()
            require(chatId.isNotBlank()) { "Chat ID required" }
            val docRef = db.collection("users").document(uid).collection("chats").document(chatId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "title" to title.trim().ifBlank { "Untitled Prompt" }.take(120),
                    "providerId" to params.provider.id.take(64),
                    "modelId" to params.modelId.trim().ifBlank { params.provider.defaultModels.first() }.take(120),
                    "systemInstruction" to params.systemInstruction.take(8000),
                    "temperature" to params.temperature.toDouble().coerceIn(0.0, 2.0),
                    "topP" to params.topP.toDouble().coerceIn(0.0, 1.0),
                    "topK" to params.topK.toLong().coerceIn(1L, 100L),
                    "maxOutputTokens" to params.maxOutputTokens.toLong().coerceIn(64L, 65536L),
                    "jsonMode" to params.jsonMode,
                    "functionCallingEnabled" to params.functionCallingEnabled,
                    "safetyLevel" to params.safetyPreset.key,
                    "messageCount" to messageCount.coerceAtLeast(0L),
                    "lastMessagePreview" to lastPreview.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun appendChatMessage(
        chatId: String,
        role: String,
        content: String,
        attachmentName: String? = null,
        attachmentType: String? = null,
        tokenEstimate: Long = 0L,
        latencyMs: Long = 0L
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            require(chatId.isNotBlank()) { "Chat ID required" }
            val docRef = db.collection("users").document(uid).collection("chats")
                .document(chatId).collection("messages").document()
            path = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to role,
                "content" to content.take(100000),
                "attachmentName" to attachmentName?.take(200),
                "attachmentType" to attachmentType?.take(80),
                "tokenEstimate" to tokenEstimate.coerceAtLeast(0L),
                "latencyMs" to latencyMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChatSession(chatId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection("users").document(uid).collection("chats").document(chatId)
            path = chatRef.path
            val messages = chatRef.collection("messages").get().await()
            val batch = db.batch()
            messages.documents.forEach { batch.delete(it.reference) }
            batch.delete(chatRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Prompt Library ---

    fun observePrompts(userId: String): Flow<List<PromptTemplate>> {
        val path = "users/$userId/prompts"
        val query = db.collection("users").document(userId).collection("prompts")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(PromptTemplate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    suspend fun savePromptTemplate(template: PromptTemplate): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/prompts"
        return try {
            val uid = requireUserId()
            val safeTitle = template.title.trim().take(120)
            val safeCategory = template.category.trim().ifBlank { "Engineering" }.take(60)
            val safeBody = template.promptBody.trim().take(20000)
            require(safeTitle.isNotBlank() && safeBody.isNotBlank()) {
                "Prompt title and body cannot be empty."
            }
            val safeTags = template.tags.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(10)

            val col = db.collection("users").document(uid).collection("prompts")
            if (template.id.isBlank()) {
                val docRef = col.document()
                path = docRef.path
                val payload = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "category" to safeCategory,
                    "systemInstruction" to template.systemInstruction.take(8000),
                    "promptBody" to safeBody,
                    "tags" to safeTags,
                    "recommendedModel" to template.recommendedModel.take(120),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(template.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "title" to safeTitle,
                        "category" to safeCategory,
                        "systemInstruction" to template.systemInstruction.take(8000),
                        "promptBody" to safeBody,
                        "tags" to safeTags,
                        "recommendedModel" to template.recommendedModel.take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(template.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePromptTemplate(promptId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/prompts/$promptId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("prompts").document(promptId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Build Studio Projects & Multi-File Explorer ---

    fun observeProjects(userId: String): Flow<List<StudioProject>> {
        val path = "users/$userId/projects"
        val query = db.collection("users").document(userId).collection("projects")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(StudioProject::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    fun observeProjectFiles(userId: String, projectId: String): Flow<List<ProjectFile>> {
        val path = "users/$userId/projects/$projectId/files"
        val query = db.collection("users").document(userId).collection("projects")
            .document(projectId).collection("files")
            .orderBy("path", Query.Direction.ASCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(ProjectFile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    suspend fun createProjectWithFiles(
        name: String,
        description: String,
        framework: String,
        entryFile: String,
        files: List<ProjectFile>
    ): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val safeName = name.trim().ifBlank { "Untitled App" }.take(100)
            val safeEntry = entryFile.trim().ifBlank { files.firstOrNull()?.path ?: "index.html" }.take(160)
            val projRef = db.collection("users").document(uid).collection("projects").document()
            path = projRef.path

            val batch = db.batch()
            batch.set(
                projRef,
                mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "description" to description.trim().take(500),
                    "framework" to framework.trim().ifBlank { "HTML / Tailwind" }.take(60),
                    "entryFile" to safeEntry,
                    "fileCount" to files.size.toLong().coerceIn(0L, 500L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            files.take(500).forEach { file ->
                val fileRef = projRef.collection("files").document()
                batch.set(
                    fileRef,
                    mapOf(
                        "userId" to uid,
                        "path" to file.path.trim().ifBlank { "file.txt" }.take(240),
                        "language" to file.language.trim().ifBlank { "plaintext" }.take(40),
                        "content" to file.content.take(200000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(projRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveProjectFile(projectId: String, file: ProjectFile, newFileCount: Long? = null): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/files"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val filesCol = projRef.collection("files")
            val safePath = file.path.trim().ifBlank { "untitled.txt" }.take(240)
            val safeLang = file.language.trim().ifBlank { "plaintext" }.take(40)

            val fileId = if (file.id.isBlank()) {
                val docRef = filesCol.document()
                path = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "path" to safePath,
                        "language" to safeLang,
                        "content" to file.content.take(200000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                docRef.id
            } else {
                val docRef = filesCol.document(file.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "path" to safePath,
                        "language" to safeLang,
                        "content" to file.content.take(200000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                file.id
            }

            if (newFileCount != null) {
                projRef.update(
                    mapOf(
                        "fileCount" to newFileCount.coerceIn(0L, 500L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                projRef.update(mapOf("updatedAt" to FieldValue.serverTimestamp())).await()
            }
            Result.success(fileId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProjectFile(projectId: String, fileId: String, remainingCount: Long): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/files/$fileId"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val fileRef = projRef.collection("files").document(fileId)
            path = fileRef.path
            fileRef.delete().await()
            projRef.update(
                mapOf(
                    "fileCount" to remainingCount.coerceIn(0L, 500L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            path = projRef.path
            val files = projRef.collection("files").get().await()
            val batch = db.batch()
            files.documents.forEach { batch.delete(it.reference) }
            batch.delete(projRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- External AI Agents & Sessions ---

    fun observeAgents(userId: String): Flow<List<AgentConfig>> {
        val path = "users/$userId/agents"
        val query = db.collection("users").document(userId).collection("agents")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(AgentConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    fun observeAgentSessions(userId: String): Flow<List<AgentSessionRecord>> {
        val path = "users/$userId/agentSessions"
        val query = db.collection("users").document(userId).collection("agentSessions")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
        return observeCollection(userId, path, query) { docs ->
            docs.mapNotNull { it.toObject(AgentSessionRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        }
    }

    suspend fun saveAgentConfig(agent: AgentConfig): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agents"
        return try {
            val uid = requireUserId()
            val safeName = agent.name.trim().take(100)
            val safeEndpoint = agent.endpointUrl.trim().take(500)
            require(safeName.isNotBlank() && safeEndpoint.isNotBlank()) {
                "Agent name and endpoint URL are required."
            }
            val col = db.collection("users").document(uid).collection("agents")
            if (agent.id.isBlank()) {
                val docRef = col.document()
                path = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to safeName,
                        "agentType" to agent.agentType,
                        "endpointUrl" to safeEndpoint,
                        "workspacePath" to agent.workspacePath.trim().take(300),
                        "modelOverride" to agent.modelOverride.trim().take(120),
                        "authMode" to agent.authMode,
                        "notes" to agent.notes.trim().take(1000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(agent.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "name" to safeName,
                        "agentType" to agent.agentType,
                        "endpointUrl" to safeEndpoint,
                        "workspacePath" to agent.workspacePath.trim().take(300),
                        "modelOverride" to agent.modelOverride.trim().take(120),
                        "authMode" to agent.authMode,
                        "notes" to agent.notes.trim().take(1000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(agent.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAgentConfig(agentId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agents/$agentId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("agents").document(agentId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAgentSession(record: AgentSessionRecord): Result<String> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/agentSessions"
        return try {
            val uid = requireUserId()
            require(record.agentId.isNotBlank()) { "Agent ID is required." }
            val col = db.collection("users").document(uid).collection("agentSessions")
            if (record.id.isBlank()) {
                val docRef = col.document()
                path = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "agentId" to record.agentId,
                        "agentType" to record.agentType,
                        "externalSessionId" to record.externalSessionId.take(200),
                        "title" to record.title.trim().ifBlank { "Agent Session" }.take(160),
                        "status" to record.status,
                        "lastSummary" to record.lastSummary.take(2000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(docRef.id)
            } else {
                val docRef = col.document(record.id)
                path = docRef.path
                docRef.update(
                    mapOf(
                        "externalSessionId" to record.externalSessionId.take(200),
                        "title" to record.title.trim().ifBlank { "Agent Session" }.take(160),
                        "status" to record.status,
                        "lastSummary" to record.lastSummary.take(2000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(record.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
