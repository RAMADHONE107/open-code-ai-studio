package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.ProjectExportHelper
import com.example.model.ProjectFile
import com.example.model.StudioProject
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioViolet
import com.example.viewmodel.DataState
import com.example.viewmodel.StudioUiState

@Composable
fun BuildStudioScreen(
    uiState: StudioUiState,
    projectsState: DataState<List<StudioProject>>,
    filesState: DataState<List<ProjectFile>>,
    onSelectProject: (StudioProject) -> Unit,
    onSelectFile: (String) -> Unit,
    onCreateBlankProject: (String, String, String) -> Unit,
    onGenerateAiProject: (String, String, String) -> Unit,
    onSaveFile: (String, ProjectFile, Long?) -> Unit,
    onDeleteFile: (String, String, Long) -> Unit,
    onRunAiAction: (String, ProjectFile, String) -> Unit,
    onShowMessage: (String) -> Unit,
    onShowError: (String) -> Unit
) {
    val context = LocalContext.current
    val projects = (projectsState as? DataState.Success)?.data.orEmpty()
    val files = (filesState as? DataState.Success)?.data.orEmpty()

    val activeProject = projects.firstOrNull { it.id == uiState.activeProjectId } ?: projects.firstOrNull()
    val activeFile = files.firstOrNull { it.id == uiState.activeFileId } ?: files.firstOrNull()

    var showAiGenDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showEditInstructionDialog by remember { mutableStateOf(false) }
    var viewTab by remember { mutableIntStateOf(0) } // 0 = Editor, 1 = Preview

    var editorText by remember(activeFile?.id, activeFile?.content) {
        mutableStateOf(activeFile?.content.orEmpty())
    }

    LaunchedEffect(activeProject?.id, uiState.activeProjectId) {
        if (uiState.activeProjectId == null && activeProject != null) {
            onSelectProject(activeProject)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        // Project header & quick actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeProject?.name ?: "Build Studio",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = activeProject?.framework ?: "Generate, edit, preview, and export multi-file projects",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showAiGenDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("build_generate_ai_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Generate")
                }
                if (activeProject != null && files.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            ProjectExportHelper.exportProjectAsZip(context, activeProject, files)
                                .onSuccess { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Export ${activeProject.name} ZIP"))
                                }
                                .onFailure { e -> onShowError(e.localizedMessage ?: "Export failed") }
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ZIP")
                    }
                }
            }
        }

        if (uiState.buildAiStreaming || uiState.buildAiStatus.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = ElectricBlue.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.buildAiStreaming) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                    }
                    Text(
                        text = uiState.buildAiStatus,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (projects.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                projects.forEach { proj ->
                    FilterChip(
                        selected = proj.id == activeProject?.id,
                        onClick = { onSelectProject(proj) },
                        label = { Text(proj.name) },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (activeProject == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = StudioViolet, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("No active workspace project", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Generate a multi-file web app, REST API, or Kotlin module with AI, or create a blank project.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { showAiGenDialog = true }) {
                            Text("Generate with AI")
                        }
                        OutlinedButton(onClick = {
                            onCreateBlankProject("Starter Web App", "Interactive HTML/JS project", "HTML / Tailwind")
                        }) {
                            Text("Blank Web App")
                        }
                    }
                }
            }
        } else {
            // File Explorer Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                files.forEach { file ->
                    FilterChip(
                        selected = file.id == activeFile?.id,
                        onClick = { onSelectFile(file.id) },
                        label = { Text(file.path, style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                }
                AssistChip(
                    onClick = { showNewFileDialog = true },
                    label = { Text("Add File") },
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Editor vs Preview Switch + AI File Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = viewTab == 0,
                    onClick = { viewTab = 0 },
                    label = { Text("Code Editor") },
                    leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = viewTab == 1,
                    onClick = { viewTab = 1 },
                    label = { Text("Preview") },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )

                if (activeFile != null) {
                    AssistChip(
                        onClick = { showEditInstructionDialog = true },
                        label = { Text("AI Edit") },
                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                    AssistChip(
                        onClick = { onRunAiAction("Explain", activeFile, "") },
                        label = { Text("Explain") },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                    AssistChip(
                        onClick = { onRunAiAction("Debug", activeFile, "") },
                        label = { Text("Debug") },
                        leadingIcon = { Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                    AssistChip(
                        onClick = { onRunAiAction("Refactor", activeFile, "") },
                        label = { Text("Refactor") },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (activeFile == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Select or create a file to start editing.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (viewTab == 0) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${activeFile.path} · ${activeFile.language}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricBlue
                            )
                            Row {
                                IconButton(
                                    onClick = {
                                        onSaveFile(
                                            activeProject.id,
                                            activeFile.copy(content = editorText),
                                            null
                                        )
                                    }
                                ) {
                                    Icon(Icons.Rounded.Save, contentDescription = "Save file")
                                }
                                if (files.size > 1) {
                                    IconButton(
                                        onClick = {
                                            onDeleteFile(
                                                activeProject.id,
                                                activeFile.id,
                                                (files.size - 1).toLong()
                                            )
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete file")
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = editorText,
                            onValueChange = { editorText = it },
                            textStyle = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                }
            } else {
                ProjectPreviewPane(
                    project = activeProject,
                    files = files,
                    activeFile = activeFile,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }

    if (showAiGenDialog) {
        GenerateProjectDialog(
            onDismiss = { showAiGenDialog = false },
            onGenerate = { name, framework, prompt ->
                showAiGenDialog = false
                onGenerateAiProject(name, framework, prompt)
            }
        )
    }

    if (showNewFileDialog && activeProject != null) {
        NewFileDialog(
            onDismiss = { showNewFileDialog = false },
            onCreate = { path, lang ->
                showNewFileDialog = false
                onSaveFile(
                    activeProject.id,
                    ProjectFile(path = path, language = lang, content = "// $path\n"),
                    (files.size + 1).toLong()
                )
            }
        )
    }

    if (showEditInstructionDialog && activeFile != null) {
        var instruction by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showEditInstructionDialog = false },
            title = { Text("AI Edit ${activeFile.path}") },
            text = {
                OutlinedTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    label = { Text("Describe the change") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEditInstructionDialog = false
                        onRunAiAction("Edit", activeFile.copy(content = editorText), instruction)
                    },
                    enabled = instruction.isNotBlank()
                ) { Text("Apply Edit") }
            },
            dismissButton = {
                TextButton(onClick = { showEditInstructionDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ProjectPreviewPane(
    project: StudioProject,
    files: List<ProjectFile>,
    activeFile: ProjectFile,
    modifier: Modifier = Modifier
) {
    val htmlFile = files.firstOrNull { it.path.endsWith(".html", ignoreCase = true) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        if (htmlFile != null) {
            val cssCombined = files.filter { it.path.endsWith(".css", ignoreCase = true) }
                .joinToString("\n") { it.content }
            val jsCombined = files.filter { it.path.endsWith(".js", ignoreCase = true) }
                .joinToString("\n") { it.content }
            val inlinedHtml = buildString {
                append(htmlFile.content)
                if (cssCombined.isNotBlank()) append("\n<style>$cssCombined</style>")
                if (jsCombined.isNotBlank()) append("\n<script>$jsCombined</script>")
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                    }
                },
                update = { webView ->
                    webView.loadDataWithBaseURL(null, inlinedHtml, "text/html", "UTF-8", null)
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text("Project Structure Inspector", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Stack: ${project.framework} · Entry: ${project.entryFile} · ${files.size} file(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                files.forEach { file ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${file.path} (${file.language})", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = file.content.take(400),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenerateProjectDialog(
    onDismiss: () -> Unit,
    onGenerate: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("AI Developer Tool") }
    var framework by remember { mutableStateOf("HTML / Tailwind") }
    var prompt by remember { mutableStateOf("") }
    val frameworks = listOf("HTML / Tailwind", "Next.js / React", "Kotlin / Compose", "Node.js / TypeScript", "Python / FastAPI")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generate Multi-File Project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    frameworks.forEach { fw ->
                        FilterChip(
                            selected = framework == fw,
                            onClick = { framework = fw },
                            label = { Text(fw) }
                        )
                    }
                }
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Describe app or website to build") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onGenerate(name, framework, prompt) },
                enabled = name.isNotBlank() && prompt.isNotBlank()
            ) { Text("Generate") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun NewFileDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit
) {
    var path by remember { mutableStateOf("src/utils.ts") }
    var language by remember { mutableStateOf("typescript") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Project File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Relative Path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = language,
                    onValueChange = { language = it },
                    label = { Text("Language") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(path, language) },
                enabled = path.isNotBlank()
            ) { Text("Create File") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
