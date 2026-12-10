package com.aura.ai.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import com.aura.ai.ui.theme.MintAccent
import com.aura.ai.ui.theme.RoseError
import com.aura.ai.ui.theme.AmberWarn
import com.aura.ai.agent.AgentScreen
import com.aura.ai.R
import com.aura.ai.voice.state.VoiceState
import com.aura.ai.voice.WakeWordPermissionRecovery
import com.aura.ai.ui.settings.WakeWordSettingsStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    wakeRequest: Int = 0,
    wakeCommand: String? = null,
    onNavigateToScreen: (AgentScreen) -> Unit = {},
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val modelStatusText = when (state.localOllamaConnectionStatus) {
        LocalOllamaConnectionStatus.CHECKING -> "Checking PC Ollama…"
        LocalOllamaConnectionStatus.CONNECTED -> state.modelName ?: "PC Ollama connected"
        LocalOllamaConnectionStatus.MODEL_MISSING -> if (state.cloudFallbackConfigured) {
            "PC model missing · cloud fallback configured"
        } else {
            "PC Ollama online · selected model missing"
        }
        LocalOllamaConnectionStatus.UNREACHABLE -> if (state.cloudFallbackConfigured) {
            "PC Ollama offline · cloud fallback configured"
        } else {
            "PC Ollama unreachable"
        }
        LocalOllamaConnectionStatus.NOT_SELECTED -> state.modelName ?: "no model connected"
    }
    val modelStatusColor = when (state.localOllamaConnectionStatus) {
        LocalOllamaConnectionStatus.CHECKING -> MaterialTheme.colorScheme.onSurfaceVariant
        LocalOllamaConnectionStatus.CONNECTED -> MintAccent
        LocalOllamaConnectionStatus.MODEL_MISSING,
        LocalOllamaConnectionStatus.UNREACHABLE -> if (state.cloudFallbackConfigured) {
            AmberWarn
        } else {
            RoseError
        }
        LocalOllamaConnectionStatus.NOT_SELECTED -> if (state.modelReady) MintAccent else RoseError
    }
    val currentOnNavigate by rememberUpdatedState(onNavigateToScreen)
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var historySearchOpen by rememberSaveable { mutableStateOf(false) }
    var historySearchQuery by rememberSaveable { mutableStateOf("") }
    val visibleTurns = remember(state.turns, historySearchQuery) {
        ConversationHistoryPolicy.matchingTurns(state.turns, historySearchQuery)
    }
    var microphonePermissionGranted by remember(context) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var showMicrophoneSettingsAction by remember(context) { mutableStateOf(false) }
    var pendingHandsFreeEnable by rememberSaveable { mutableStateOf(false) }
    var waitingForHandsFreeSettingsGrant by rememberSaveable { mutableStateOf(false) }
    var noticeDetails by remember { mutableStateOf<String?>(null) }
    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        microphonePermissionGranted = granted
        if (granted) {
            showMicrophoneSettingsAction = false
            viewModel.toggleListening()
        } else {
            showMicrophoneSettingsAction = true
            viewModel.showBanner("Allow microphone access in Android settings to use voice input.")
        }
    }
    val requestSpeechInput: () -> Unit = {
        when {
            state.speaking -> viewModel.stopSpeaking()
            state.listening -> viewModel.toggleListening()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
                viewModel.toggleListening()
            else -> microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val wakeNotificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.setWakeWordEnabled(true)
        if (!granted) {
            viewModel.showBanner("Hands-free can still run, but Android is hiding Aura’s quiet status notification. Allow Aura notifications to see when the listener is ready.")
        }
    }
    val enableHandsFree: () -> Unit = {
        pendingHandsFreeEnable = false
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            wakeNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setWakeWordEnabled(true)
        }
        Unit
    }
    val wakeWordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        microphonePermissionGranted = granted
        if (granted) {
            pendingHandsFreeEnable = false
            waitingForHandsFreeSettingsGrant = false
            showMicrophoneSettingsAction = false
            enableHandsFree()
        } else {
            pendingHandsFreeEnable = true
            waitingForHandsFreeSettingsGrant = false
            showMicrophoneSettingsAction = true
            viewModel.showBanner("Allow microphone access to let Aura hear ‘Yo, yo, yo’ while hands-free is on.")
        }
    }
    val requestHandsFreeStart: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            pendingHandsFreeEnable = false
            waitingForHandsFreeSettingsGrant = false
            enableHandsFree()
        } else {
            pendingHandsFreeEnable = true
            waitingForHandsFreeSettingsGrant = false
            wakeWordPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
        Unit
    }
    DisposableEffect(
        lifecycleOwner,
        context,
        showMicrophoneSettingsAction,
        pendingHandsFreeEnable,
        waitingForHandsFreeSettingsGrant,
        state.wakeWordEnabled,
        state.voiceState,
    ) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshLocalOllamaStatus()
                val permissionIsGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                microphonePermissionGranted = permissionIsGranted
                val shouldEnableHandsFree = waitingForHandsFreeSettingsGrant &&
                    WakeWordPermissionRecovery.shouldEnableAfterSettingsReturn(
                        handsFreeEnableWasRequested = pendingHandsFreeEnable,
                        wakeWordEnabled = state.wakeWordEnabled,
                        microphonePermissionIsGranted = permissionIsGranted,
                    )
                if (shouldEnableHandsFree) {
                    showMicrophoneSettingsAction = false
                    pendingHandsFreeEnable = false
                    waitingForHandsFreeSettingsGrant = false
                    viewModel.dismissBanner()
                    enableHandsFree()
                } else if (WakeWordPermissionRecovery.shouldResumeOptedInListener(
                        wakeWordEnabled = state.wakeWordEnabled,
                        microphonePermissionIsGranted = permissionIsGranted,
                        voiceState = state.voiceState,
                    )
                ) {
                    viewModel.setWakeWordEnabled(true)
                }
                if (showMicrophoneSettingsAction && permissionIsGranted) {
                    showMicrophoneSettingsAction = false
                    viewModel.dismissBanner()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(visibleTurns.size, visibleTurns.lastOrNull()?.text, historySearchQuery) {
        if (historySearchQuery.isBlank() && visibleTurns.isNotEmpty()) {
            listState.animateScrollToItem(visibleTurns.lastIndex)
        }
    }

    LaunchedEffect(wakeRequest) {
        if (wakeRequest > 0) viewModel.activateFromWakePhrase(wakeCommand)
    }


    LaunchedEffect(viewModel) {
        viewModel.navigationRequests.collect { screen -> currentOnNavigate(screen) }
    }

    noticeDetails?.let { details ->
        AlertDialog(
            onDismissRequest = { noticeDetails = null },
            title = { Text("Aura details") },
            text = {
                Text(
                    details,
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { noticeDetails = null }) { Text("Close") }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = "Aura robot skull",
                        modifier = Modifier.size(36.dp),
                    )
                    // The title keeps the remaining width and stays on one line so the
                    // provider/model line below it is always laid out. The hands-free
                    // action in `actions` is width-capped, so it cannot squeeze this
                    // column down to a few pixels (which previously clipped the title
                    // to "A"/"ur" and pushed the status line out of the app bar).
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Aura AI",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = modelStatusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = modelStatusColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
            actions = {
                IconButton(
                    onClick = {
                        historySearchOpen = !historySearchOpen
                        if (!historySearchOpen) historySearchQuery = ""
                    },
                    enabled = state.historyLoaded,
                ) {
                    Icon(
                        imageVector = if (historySearchOpen) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = if (historySearchOpen) "Close chat search" else "Search saved chat",
                    )
                }
                TextButton(
                    onClick = {
                        if (state.wakeWordEnabled) {
                            pendingHandsFreeEnable = false
                            waitingForHandsFreeSettingsGrant = false
                            viewModel.setWakeWordEnabled(false)
                        } else {
                            requestHandsFreeStart()
                        }
                    },
                    modifier = Modifier.widthIn(max = 150.dp),
                ) {
                    Icon(
                        if (state.wakeWordEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                        contentDescription = if (state.wakeWordEnabled) "Turn hands-free off" else "Turn hands-free on",
                        tint = if (state.wakeWordEnabled) MintAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = if (state.wakeWordEnabled) "Hands-free ON" else "Turn on hands-free",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )

        if (historySearchOpen) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = historySearchQuery,
                    onValueChange = { historySearchQuery = it },
                    modifier = Modifier.weight(1f),
                    enabled = state.historyLoaded,
                    singleLine = true,
                    label = { Text("Search saved chat") },
                    trailingIcon = if (historySearchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { historySearchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear chat search")
                            }
                        }
                    } else {
                        null
                    },
                )
                TextButton(
                    onClick = {
                        val transcript = ConversationHistoryPolicy.transcriptForClipboard(state.turns)
                        if (transcript.isNotBlank()) {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Aura conversation", transcript))
                            Toast.makeText(context, "Copied conversation", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = state.turns.any { it.text.isNotBlank() },
                ) {
                    Text("Copy all")
                }
            }
            Text(
                text = if (historySearchQuery.isBlank()) {
                    "${state.turns.size} saved messages"
                } else {
                    "${visibleTurns.size} matching messages"
                },
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Button(
            onClick = requestSpeechInput,
            enabled = state.historyLoaded && (!state.busy || state.listening || state.speaking),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).heightIn(min = 48.dp),
        ) {
            val (icon, label) = when {
                state.speaking -> Icons.Filled.GraphicEq to "Stop speaking"
                state.listening -> Icons.Filled.Stop to "Stop listening"
                else -> Icons.Filled.Mic to "Tap to speak to Aura"
            }
            Icon(icon, contentDescription = label)
            Spacer(Modifier.size(8.dp))
            Text(label)
        }

        state.lastResponseLabel?.let { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        if (state.wakeWordEnabled) {
            HandsFreeStatus(
                state = state.voiceState,
                errorMessage = state.voiceErrorMessage,
                transcriptPreview = state.voiceTranscriptPreview,
                microphonePermissionGranted = microphonePermissionGranted,
                onResume = requestHandsFreeStart,
                onOpenSettings = {
                    waitingForHandsFreeSettingsGrant = pendingHandsFreeEnable
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        },
                    )
                },
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.MicOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Wake phrase is off", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Tap Enable to let Aura listen for ‘Yo, yo, yo.’",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = requestHandsFreeStart) { Text("Enable") }
                }
            }
        }

        state.providerSetupMessage?.let { message ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { currentOnNavigate(AgentScreen.SETTINGS) }) {
                            Text("AI settings")
                        }
                        TextButton(onClick = { noticeDetails = message }) {
                            Text("Details")
                        }
                    }
                }
            }
        }

        // A problem is reported as one quiet line with a Details option. It used to be a
        // three-line card in the middle of the screen that covered the conversation.
        state.banner?.let { banner ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(AmberWarn),
                    )
                    Text(
                        banner,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    if (banner.length > 70) {
                        TextButton(onClick = { noticeDetails = banner }) { Text("Details") }
                    }
                    if (showMicrophoneSettingsAction) {
                        TextButton(onClick = {
                            waitingForHandsFreeSettingsGrant = pendingHandsFreeEnable
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                },
                            )
                        }) {
                            Text("Settings")
                        }
                    }
                    IconButton(onClick = viewModel::dismissBanner) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss message", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Provider fallback is diagnostics: one grey line under the model label, no bubble.
        state.providerFallbackNote?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarn,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        // A speech problem is a quiet status line. It never becomes a card over the
        // transcript, and the provider's own error text stays in Voice settings.
        state.speechNote?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        // A task that started before the app closed waits here until the owner decides. It sits
        // above the transcript so it is visible without scrolling back through the conversation.
        state.interruptedTask?.let { task ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text("Interrupted task", style = MaterialTheme.typography.labelLarge)
                    Text(
                        task.objective,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        task.progress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = viewModel::resumeInterruptedTask,
                            enabled = !state.busy,
                        ) { Text("Resume") }
                        TextButton(
                            onClick = viewModel::discardInterruptedTask,
                            enabled = !state.busy,
                        ) { Text("Discard") }
                    }
                }
            }
        }

        if (visibleTurns.isEmpty()) {
            if (historySearchQuery.isNotBlank() && state.turns.isNotEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No saved messages match that search.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                EmptyState(Modifier.weight(1f))
            }
        } else {
            val showScrollToLatest by remember(listState, visibleTurns.size) {
                derivedStateOf {
                    val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    lastVisibleItem < visibleTurns.lastIndex
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(visibleTurns, key = { it.id }) { turn ->
                        MessageBubble(
                            turn,
                            retryEnabled = !state.busy,
                            onRetry = viewModel::retry,
                            onOpenAssistantAccess = { currentOnNavigate(AgentScreen.ASSISTANT_ACCESS) },
                        )
                    }
                }

                if (showScrollToLatest) {
                    androidx.compose.material3.FloatingActionButton(
                        onClick = {
                            val lastIndex = visibleTurns.lastIndex
                            if (lastIndex >= 0) {
                                coroutineScope.launch { listState.animateScrollToItem(lastIndex) }
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Scroll to latest message")
                    }
                }
            }
        }

        Composer(
            input = state.input,
            busy = state.busy,
            listening = state.listening,
            speaking = state.speaking,
            partial = state.partialSpeech,
            enabled = state.historyLoaded,
            onInput = viewModel::onInputChange,
            onSend = { viewModel.send() },
            onCancel = viewModel::cancelRequest,
            onMic = requestSpeechInput,
            onStopSpeak = viewModel::stopSpeaking,
        )
    }
}

@Composable
private fun HandsFreeStatus(
    state: VoiceState,
    errorMessage: String?,
    transcriptPreview: String,
    microphonePermissionGranted: Boolean,
    onResume: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Hands-free", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = if (!microphonePermissionGranted) {
                        "Microphone access is off. Allow it in Android app settings for Aura to hear ‘Yo, yo, yo.’"
                    } else errorMessage?.takeIf(String::isNotBlank)
                        ?: when (state) {
                            VoiceState.INACTIVE -> "The listener isn't running."
                            VoiceState.STARTING -> "Starting the offline wake listener…"
                            VoiceState.STANDBY -> "Ready quietly. Say “Yo, yo, yo.”"
                            VoiceState.WAKE_WORD_DETECTED -> "Wake phrase heard. Listening for your request."
                            VoiceState.LISTENING -> "Listening. You can speak naturally."
                            VoiceState.PROCESSING -> "Working on your request."
                            VoiceState.SPEAKING -> "Aura is speaking. You can interrupt."
                            VoiceState.INTERRUPTED -> "Aura paused. Go ahead."
                            VoiceState.ERROR -> "The listener hit a problem. Aura is retrying."
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (!microphonePermissionGranted || !errorMessage.isNullOrBlank() || state == VoiceState.ERROR) {
                        RoseError
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (transcriptPreview.isNotBlank()) {
                    Text(
                        text = "Heard: $transcriptPreview",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!microphonePermissionGranted) {
                TextButton(onClick = onOpenSettings) { Text("Open settings") }
            } else if (WakeWordSettingsStatus.canResume(state)) {
                TextButton(onClick = onResume) {
                    Text(if (state == VoiceState.ERROR) "Try again" else "Resume")
                }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "Aura robot skull",
                modifier = Modifier.size(88.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text("Aura AI", style = MaterialTheme.typography.headlineLarge, color = MintAccent)
            Spacer(Modifier.height(8.dp))
            Text(
                "Ask Aura for help. It can understand, plan, use available tools, and explain what it did.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MessageBubble(
    turn: ChatTurn,
    retryEnabled: Boolean,
    onRetry: (Long) -> Unit,
    onOpenAssistantAccess: () -> Unit,
) {
    val context = LocalContext.current
    val alignment = if (turn.isUser) Alignment.End else Alignment.Start
    Column(Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        if (!turn.isUser && turn.trace.isNotEmpty()) {
            AgentTrace(turn.trace, Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
        val bubbleColor = when {
            turn.isUser -> MaterialTheme.colorScheme.primary
            turn.error -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
            else -> MaterialTheme.colorScheme.surface
        }
        val textColor = when {
            turn.isUser -> MaterialTheme.colorScheme.onPrimary
            turn.error -> RoseError
            else -> MaterialTheme.colorScheme.onSurface
        }
        if (turn.text.isNotBlank() || !turn.isUser) {
            Surface(
                color = bubbleColor,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.widthIn(max = 560.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (turn.text.isBlank() && turn.streaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MintAccent,
                        )
                    } else {
                        if (turn.isUser) {
                            Text(turn.text, style = MaterialTheme.typography.bodyLarge, color = textColor)
                        } else {
                            val annotated = remember(turn.text) { ChatMessageLinks.annotated(turn.text) }
                            Text(annotated, style = MaterialTheme.typography.bodyLarge.copy(color = textColor))
                        }
                    }
                }
            }
            if (!turn.isUser && turn.interrupted) {
                Text(
                    "I stopped here when you spoke.",
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (turn.text.isNotBlank() && !turn.streaming) {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Aura chat message", turn.text))
                    Toast.makeText(context, "Copied message", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Copy")
                }
            }
        }
        if (!turn.isUser && turn.error) {
            if (ChatPermissionActionPolicy.shouldOfferAssistantAccess(isError = true, message = turn.text)) {
                TextButton(onClick = onOpenAssistantAccess) {
                    Text("Open Assistant access")
                }
            }
            TextButton(onClick = { onRetry(turn.id) }, enabled = retryEnabled) {
                Text("Retry response")
            }
        }
    }
}

@Composable
private fun Composer(
    input: String,
    busy: Boolean,
    listening: Boolean,
    speaking: Boolean,
    partial: String,
    enabled: Boolean,
    onInput: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    onMic: () -> Unit,
    onStopSpeak: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            if (partial.isNotBlank()) {
                Text(
                    if (listening) partial else "Heard: $partial",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MintAccent,
                    modifier = Modifier.padding(bottom = 8.dp, start = 4.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInput,
                    modifier = Modifier.weight(1f),
                    enabled = enabled && !busy,
                    placeholder = {
                        Text(if (listening) "Listening…" else "Message Aura")
                    },
                    shape = RoundedCornerShape(14.dp),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                )

                Spacer(Modifier.size(8.dp))

                val micTint = if (listening) RoseError else MintAccent
                TextButton(onClick = if (speaking) onStopSpeak else onMic, enabled = enabled && !busy) {
                    val icon = when {
                        speaking -> Icons.Filled.GraphicEq
                        listening -> Icons.Filled.Stop
                        else -> Icons.Filled.Mic
                    }
                    Icon(icon, contentDescription = null, tint = micTint)
                    Spacer(Modifier.size(4.dp))
                    Text(if (listening || speaking) "Stop" else "Speak", maxLines = 1)
                }

                if (busy) {
                    IconButton(
                        onClick = onCancel,
                        enabled = enabled,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop response", tint = RoseError)
                    }
                } else {
                    IconButton(
                        onClick = onSend,
                        enabled = enabled && input.isNotBlank(),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (enabled && input.isNotBlank()) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (enabled && input.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
