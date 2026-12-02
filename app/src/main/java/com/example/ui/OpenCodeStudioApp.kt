package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.StudioFirestoreRepository
import com.example.data.StudioPreferences
import com.example.model.AgentType
import com.example.model.StudioDestination
import com.example.security.EncryptedSecretVault
import com.example.ui.screens.AgentsWorkspaceScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BuildStudioScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PlaygroundScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.PromptLibraryScreen
import com.example.ui.screens.RunSettingsPanel
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.OpenCodeStudioTheme
import com.example.viewmodel.DataState
import com.example.viewmodel.StudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

import android.util.Log

private const val DEFAULT_WEB_CLIENT_ID_PLACEHOLDER =
    "NOT_CONFIGURED.apps.googleusercontent.com"

@Composable
fun OpenCodeStudioRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { StudioPreferences(context) }
    val userSettings by preferences.settingsFlow.collectAsStateWithLifecycle(initialValue = com.example.data.StudioUserSettings())

    var currentUser by remember { mutableStateOf<FirebaseUser?>(null) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        try {
            Firebase.auth.addAuthStateListener(listener)
        } catch (e: Exception) {
            Log.w("OpenCodeStudio", "Could not add AuthStateListener: ${e.message}", e)
        }
        onDispose {
            try { Firebase.auth.removeAuthStateListener(listener) } catch (_: Exception) {}
        }
    }

    val defaultWebClientId = remember(context) {
        try {
            context.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            DEFAULT_WEB_CLIENT_ID_PLACEHOLDER
        }
    }
    val isGoogleConfigured = defaultWebClientId != DEFAULT_WEB_CLIENT_ID_PLACEHOLDER

    LaunchedEffect(Unit) {
        try {
            currentUser = Firebase.auth.currentUser
        } catch (e: Exception) {
            Log.w("OpenCodeStudio", "Could not read FirebaseAuth.currentUser: ${e.message}", e)
        }
        if (currentUser == null && isGoogleConfigured) {
            val credentialManager = CredentialManager.create(context)
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope
            )
        }
    }


    OpenCodeStudioTheme(darkTheme = userSettings.darkTheme) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                isGoogleConfigured = isGoogleConfigured
            )
        } else {
            key(user.uid) {
                AuthenticatedStudioWorkbench(user = user)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedStudioWorkbench(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StudioViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StudioViewModel(
                    repository = StudioFirestoreRepository(db),
                    preferences = StudioPreferences(app),
                    secretVault = EncryptedSecretVault(app),
                    currentUserId = user.uid
                )
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val promptsState by viewModel.promptsState.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val projectFilesState by viewModel.activeProjectFilesState.collectAsStateWithLifecycle()
    val agentsState by viewModel.agentsState.collectAsStateWithLifecycle()
    val agentSessionsState by viewModel.agentSessionsState.collectAsStateWithLifecycle()

    if (uiState.destination != StudioDestination.PLAYGROUND) {
        BackHandler {
            viewModel.navigateTo(StudioDestination.PLAYGROUND)
        }
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val activeSession = (chatsState as? DataState.Success)?.data?.firstOrNull { it.id == uiState.activeChatId }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 900.dp

        val mainWorkspaceContent: @Composable () -> Unit = {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        navigationIcon = {
                            if (!isWideScreen) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("open_sidebar_button")
                                ) {
                                    Icon(Icons.Rounded.Menu, contentDescription = "Open navigation sidebar")
                                }
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = if (uiState.destination == StudioDestination.PLAYGROUND) {
                                        uiState.activeChatTitle
                                    } else {
                                        uiState.destination.label
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "OPEN CODE STUDIO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.toggleConfigPanel() },
                                modifier = Modifier.testTag("toggle_config_panel")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "Toggle AI Run Settings",
                                    tint = if (uiState.isConfigPanelOpen) ElectricBlue else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    )
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        // Dismissible error or status banner
                        AnimatedVisibility(visible = !uiState.errorMessage.isNullOrBlank() || !uiState.statusBanner.isNullOrBlank()) {
                            val isError = !uiState.errorMessage.isNullOrBlank()
                            val msg = uiState.errorMessage ?: uiState.statusBanner.orEmpty()
                            Surface(
                                color = if (isError) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                } else {
                                    ElectricBlue.copy(alpha = 0.15f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isError) MaterialTheme.colorScheme.error else ElectricBlue
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { viewModel.clearNotices() }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss notice", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (uiState.destination) {
                                StudioDestination.PLAYGROUND -> PlaygroundScreen(
                                    uiState = uiState,
                                    messagesState = messagesState,
                                    activeSession = activeSession,
                                    onPromptChange = viewModel::updatePromptInput,
                                    onComparePromptChange = viewModel::updateComparePromptInput,
                                    onToggleCompare = viewModel::toggleCompareMode,
                                    onSend = { viewModel.sendPlaygroundPrompt() },
                                    onStop = viewModel::stopStreaming,
                                    onRerun = viewModel::rerunLastPrompt,
                                    onSaveConfig = viewModel::saveCurrentChatConfiguration,
                                    onAttach = viewModel::setPendingAttachment,
                                    onOpenConfigPanel = { viewModel.toggleConfigPanel(true) },
                                    onShowMessage = viewModel::showMessage
                                )
                                StudioDestination.BUILD_STUDIO -> BuildStudioScreen(
                                    uiState = uiState,
                                    projectsState = projectsState,
                                    filesState = projectFilesState,
                                    onSelectProject = viewModel::selectProject,
                                    onSelectFile = viewModel::selectProjectFile,
                                    onCreateBlankProject = viewModel::createEmptyProject,
                                    onGenerateAiProject = viewModel::generateProjectWithAi,
                                    onSaveFile = viewModel::saveProjectFileContent,
                                    onDeleteFile = viewModel::deleteProjectFile,
                                    onRunAiAction = viewModel::runAiFileAction,
                                    onShowMessage = viewModel::showMessage,
                                    onShowError = viewModel::showError
                                )
                                StudioDestination.AI_AGENTS -> AgentsWorkspaceScreen(
                                    modeFilter = null,
                                    uiState = uiState,
                                    agentsState = agentsState,
                                    sessionsState = agentSessionsState,
                                    onSelectAgent = viewModel::selectAgent,
                                    onSaveAgent = viewModel::saveAgentProfile,
                                    onDeleteAgent = viewModel::deleteAgent,
                                    onCheckHealth = viewModel::checkAgentHealth,
                                    onCreateRemoteSession = viewModel::createRemoteAgentSession,
                                    onSelectRemoteSession = viewModel::selectRemoteSession,
                                    onDispatchInstruction = viewModel::dispatchAgentInstruction
                                )
                                StudioDestination.OPENCODE -> AgentsWorkspaceScreen(
                                    modeFilter = AgentType.OPENCODE,
                                    uiState = uiState,
                                    agentsState = agentsState,
                                    sessionsState = agentSessionsState,
                                    onSelectAgent = viewModel::selectAgent,
                                    onSaveAgent = viewModel::saveAgentProfile,
                                    onDeleteAgent = viewModel::deleteAgent,
                                    onCheckHealth = viewModel::checkAgentHealth,
                                    onCreateRemoteSession = viewModel::createRemoteAgentSession,
                                    onSelectRemoteSession = viewModel::selectRemoteSession,
                                    onDispatchInstruction = viewModel::dispatchAgentInstruction
                                )
                                StudioDestination.HERMES -> AgentsWorkspaceScreen(
                                    modeFilter = AgentType.HERMES,
                                    uiState = uiState,
                                    agentsState = agentsState,
                                    sessionsState = agentSessionsState,
                                    onSelectAgent = viewModel::selectAgent,
                                    onSaveAgent = viewModel::saveAgentProfile,
                                    onDeleteAgent = viewModel::deleteAgent,
                                    onCheckHealth = viewModel::checkAgentHealth,
                                    onCreateRemoteSession = viewModel::createRemoteAgentSession,
                                    onSelectRemoteSession = viewModel::selectRemoteSession,
                                    onDispatchInstruction = viewModel::dispatchAgentInstruction
                                )
                                StudioDestination.PROMPT_LIBRARY -> PromptLibraryScreen(
                                    promptsState = promptsState,
                                    onSavePrompt = viewModel::savePrompt,
                                    onDeletePrompt = viewModel::deletePrompt,
                                    onUseInPlayground = viewModel::loadPromptIntoPlayground,
                                    onImportJson = viewModel::importPromptsJson
                                )
                                StudioDestination.PROJECTS -> ProjectsScreen(
                                    projectsState = projectsState,
                                    onOpenProject = viewModel::selectProject,
                                    onCreateProject = viewModel::createEmptyProject,
                                    onDeleteProject = viewModel::deleteProject
                                )
                                StudioDestination.HISTORY -> HistoryScreen(
                                    chatsState = chatsState,
                                    onOpenChat = viewModel::openChatSession,
                                    onDeleteChat = viewModel::deleteChat
                                )
                                StudioDestination.SETTINGS -> SettingsScreen(
                                    userEmail = user.email.orEmpty(),
                                    userName = user.displayName.orEmpty(),
                                    settings = settings,
                                    maskedKeyLookup = viewModel::maskedProviderKey,
                                    onToggleDarkTheme = viewModel::setDarkTheme,
                                    onSaveProviderConfig = viewModel::saveProviderSettings,
                                    onClearProviderKey = viewModel::clearProviderKey,
                                    onSignOut = {
                                        signOut(credentialManager, scope)
                                    }
                                )
                            }
                        }
                    }

                    // Persistent collapsible Right Configuration Panel on wide screens
                    if (isWideScreen && uiState.isConfigPanelOpen) {
                        RunSettingsPanel(
                            params = uiState.params,
                            availableModels = viewModel.discoveredModelsFor(uiState.params.provider),
                            isFetchingModels = uiState.isFetchingModels,
                            onSelectProvider = viewModel::selectProvider,
                            onUpdateParams = viewModel::updateParameters,
                            onRefreshModels = viewModel::refreshProviderModels,
                            onSaveConfig = viewModel::saveCurrentChatConfiguration,
                            onClose = { viewModel.toggleConfigPanel(false) },
                            modifier = Modifier
                                .width(320.dp)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(256.dp)
                        .fillMaxHeight()
                ) {
                    StudioSidebarContent(
                        activeDestination = uiState.destination,
                        userEmail = user.email.orEmpty(),
                        onNewChat = { viewModel.startNewChat() },
                        onNavigate = { viewModel.navigateTo(it) }
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    mainWorkspaceContent()
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.width(284.dp)
                    ) {
                        StudioSidebarContent(
                            activeDestination = uiState.destination,
                            userEmail = user.email.orEmpty(),
                            onNewChat = {
                                viewModel.startNewChat()
                                scope.launch { drawerState.close() }
                            },
                            onNavigate = { dest ->
                                viewModel.navigateTo(dest)
                                scope.launch { drawerState.close() }
                            }
                        )
                    }
                },
                content = mainWorkspaceContent
            )
        }

        // Compact screen Right Configuration Panel as ModalBottomSheet
        if (!isWideScreen && uiState.isConfigPanelOpen) {
            ModalBottomSheet(
                onDismissRequest = { viewModel.toggleConfigPanel(false) },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                RunSettingsPanel(
                    params = uiState.params,
                    availableModels = viewModel.discoveredModelsFor(uiState.params.provider),
                    isFetchingModels = uiState.isFetchingModels,
                    onSelectProvider = viewModel::selectProvider,
                    onUpdateParams = viewModel::updateParameters,
                    onRefreshModels = viewModel::refreshProviderModels,
                    onSaveConfig = viewModel::saveCurrentChatConfiguration,
                    onClose = { viewModel.toggleConfigPanel(false) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun StudioSidebarContent(
    activeDestination: StudioDestination,
    userEmail: String,
    onNewChat: () -> Unit,
    onNavigate: (StudioDestination) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
    ) {
        // Brand Logo Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElectricBlue.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = "Open Code Studio Logo",
                    tint = ElectricBlue,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text("OPEN CODE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("STUDIO", style = MaterialTheme.typography.labelSmall, color = ElectricBlue)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Button(
            onClick = onNewChat,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("new_chat_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("New Chat")
        }

        Spacer(modifier = Modifier.height(14.dp))

        StudioDestination.entries.forEach { dest ->
            val selected = activeDestination == dest
            NavigationDrawerItem(
                selected = selected,
                onClick = { onNavigate(dest) },
                icon = {
                    Icon(
                        imageVector = iconForDestination(dest),
                        contentDescription = dest.label,
                        modifier = Modifier.size(20.dp)
                    )
                },
                label = {
                    Text(dest.label, style = MaterialTheme.typography.labelLarge)
                },
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = ElectricBlue.copy(alpha = 0.16f),
                    selectedIconColor = ElectricBlue,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .testTag("nav_${dest.route}")
            )
        }

        Spacer(modifier = Modifier.weight(1f, fill = false))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 12.dp))

        Text(
            text = userEmail.ifBlank { "Signed in" },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Text(
            text = "Your Open Source AI Development Workspace",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun iconForDestination(dest: StudioDestination): ImageVector = when (dest) {
    StudioDestination.PLAYGROUND -> Icons.Rounded.AutoAwesome
    StudioDestination.BUILD_STUDIO -> Icons.Rounded.Build
    StudioDestination.AI_AGENTS -> Icons.Rounded.Hub
    StudioDestination.OPENCODE -> Icons.Rounded.Terminal
    StudioDestination.HERMES -> Icons.Rounded.SmartToy
    StudioDestination.PROMPT_LIBRARY -> Icons.Rounded.Bookmarks
    StudioDestination.PROJECTS -> Icons.Rounded.Folder
    StudioDestination.HISTORY -> Icons.Rounded.History
    StudioDestination.SETTINGS -> Icons.Rounded.Settings
}
