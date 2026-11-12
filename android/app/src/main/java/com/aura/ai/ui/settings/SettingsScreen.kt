package com.aura.ai.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.ai.data.remote.ollama.OllamaModel
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.ui.theme.MintAccent
import com.aura.ai.ui.theme.RoseError
import com.aura.ai.ui.theme.TextFaint
import com.aura.ai.voice.WakeWordPermissionRecovery
import com.aura.ai.voice.WakeWordPermissionActionPolicy
import com.aura.ai.voice.AustrianVoiceDesignStyle
import com.aura.ai.voice.state.VoiceState
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val conn by viewModel.conn.collectAsStateWithLifecycle()
    val wakeWordMessage by viewModel.wakeWordMessage.collectAsStateWithLifecycle()
    val speechVoices by viewModel.speechVoices.collectAsStateWithLifecycle()
    val speechVoiceGenderOverrides by viewModel.speechVoiceGenderOverrides.collectAsStateWithLifecycle()
    val previewingVoiceId by viewModel.previewingVoiceId.collectAsStateWithLifecycle()
    val elevenLabsUi by viewModel.elevenLabsUi.collectAsStateWithLifecycle()
    val speechError by viewModel.speechError.collectAsStateWithLifecycle()
    val wakeVoiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val wakeVoiceError by viewModel.voiceStateError.collectAsStateWithLifecycle()
    val localHistory by viewModel.localHistory.collectAsStateWithLifecycle()
    var confirmClearLocalHistory by remember { mutableStateOf(false) }
    var showCloudModelPicker by remember { mutableStateOf(false) }
    var showSpeechVoicePicker by remember { mutableStateOf(false) }
    var editingElevenLabsKey by rememberSaveable { mutableStateOf(false) }
    var showLocalModelInstall by remember(conn.models.isEmpty(), settings.selectedModel) {
        mutableStateOf(OllamaSavedModelDisplayPolicy.shouldExpandInstaller(conn.models, settings.selectedModel))
    }
    var cloudModelSearch by remember { mutableStateOf("") }
    var speechRate by remember(settings.speechRatePercent) { mutableFloatStateOf(settings.speechRatePercent.toFloat()) }
    var speechPitch by remember(settings.speechPitchPercent) { mutableFloatStateOf(settings.speechPitchPercent.toFloat()) }
    LaunchedEffect(elevenLabsUi.busy, elevenLabsUi.keyConfigured, elevenLabsUi.apiKeyDraft) {
        if (elevenLabsUi.keyConfigured && !elevenLabsUi.busy && elevenLabsUi.apiKeyDraft.isBlank()) {
            editingElevenLabsKey = false
        }
    }
    val visibleCloudModels = remember(conn.cloudModels, cloudModelSearch) {
        val query = cloudModelSearch.trim()
        if (query.isBlank()) conn.cloudModels
        else conn.cloudModels.filter { "${it.name} ${it.id}".contains(query, ignoreCase = true) }
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var microphonePermissionGranted by remember(context) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var batteryOptimizationIgnored by remember(context) {
        mutableStateOf(isBatteryOptimizationIgnored(context))
    }
    var showWakeWordSettingsAction by remember(context) { mutableStateOf(false) }
    var pendingHandsFreeEnable by rememberSaveable { mutableStateOf(false) }
    var waitingForHandsFreeSettingsGrant by rememberSaveable { mutableStateOf(false) }
    var reminderNotificationsEnabled by remember(context) {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    DisposableEffect(
        lifecycleOwner,
        context,
        settings.wakeWordEnabled,
        wakeVoiceState,
        pendingHandsFreeEnable,
        waitingForHandsFreeSettingsGrant,
    ) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val permissionWasGranted = microphonePermissionGranted
                val permissionIsGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                microphonePermissionGranted = permissionIsGranted
                batteryOptimizationIgnored = isBatteryOptimizationIgnored(context)
                if (permissionIsGranted) showWakeWordSettingsAction = false
                reminderNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
                if (
                    waitingForHandsFreeSettingsGrant &&
                    WakeWordPermissionRecovery.shouldEnableAfterSettingsReturn(
                        handsFreeEnableWasRequested = pendingHandsFreeEnable,
                        wakeWordEnabled = settings.wakeWordEnabled,
                        microphonePermissionIsGranted = permissionIsGranted,
                    )
                ) {
                    pendingHandsFreeEnable = false
                    waitingForHandsFreeSettingsGrant = false
                    viewModel.setWakeWord(true)
                }
                if (WakeWordPermissionRecovery.shouldRestart(
                        wakeWordEnabled = settings.wakeWordEnabled,
                        microphonePermissionWasGranted = permissionWasGranted,
                        microphonePermissionIsGranted = permissionIsGranted,
                    )
                ) {
                    viewModel.setWakeWord(true)
                } else if (WakeWordPermissionRecovery.shouldResumeOptedInListener(
                        wakeWordEnabled = settings.wakeWordEnabled,
                        microphonePermissionIsGranted = permissionIsGranted,
                        voiceState = wakeVoiceState,
                    )
                ) {
                    viewModel.setWakeWord(true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val gmailAuthorizationClient = remember(context) { Identity.getAuthorizationClient(context) }
    val gmailAuthorizationRequest = remember {
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SettingsRepository.GMAIL_READONLY_SCOPE)))
            .build()
    }
    val gmailSendAuthorizationRequest = remember {
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SettingsRepository.GMAIL_SEND_SCOPE)))
            .build()
    }
    val gmailAuthorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            viewModel.gmailAuthorizationFailed("Google Gmail authorization was cancelled or did not complete.")
        } else {
            runCatching { gmailAuthorizationClient.getAuthorizationResultFromIntent(result.data!!) }
                .onSuccess { authorization ->
                    viewModel.saveGmailAuthorization(authorization.accessToken.orEmpty(), authorization.grantedScopes)
                }
                .onFailure { error ->
                    viewModel.gmailAuthorizationFailed(error.message ?: "Google did not complete Gmail authorization.")
                }
        }
    }
    val gmailSendAuthorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            viewModel.gmailSendAuthorizationFailed("Google Gmail send authorization was cancelled or did not complete.")
        } else {
            runCatching { gmailAuthorizationClient.getAuthorizationResultFromIntent(result.data!!) }
                .onSuccess { authorization ->
                    viewModel.saveGmailSendAuthorization(authorization.accessToken.orEmpty(), authorization.grantedScopes)
                }
                .onFailure { error ->
                    viewModel.gmailSendAuthorizationFailed(error.message ?: "Google did not complete Gmail send authorization.")
                }
        }
    }
    val wakeWordPermissionRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        microphonePermissionGranted = granted
        if (granted) {
            pendingHandsFreeEnable = false
            waitingForHandsFreeSettingsGrant = false
            viewModel.setWakeWord(true)
        }
        else {
            pendingHandsFreeEnable = true
            waitingForHandsFreeSettingsGrant = false
            showWakeWordSettingsAction = true
            viewModel.reportWakeWordPermissionDenied()
        }
    }
    val reminderNotificationPermissionRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        reminderNotificationsEnabled = granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun requestReminderNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            reminderNotificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            reminderNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun openReminderNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }
        context.startActivity(intent)
    }

    fun openBatteryOptimizationSettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.onFailure {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                },
            )
        }
    }

    fun toggleWakeWord(enabled: Boolean) {
        if (!enabled) {
            pendingHandsFreeEnable = false
            waitingForHandsFreeSettingsGrant = false
            viewModel.setWakeWord(false)
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            microphonePermissionGranted = true
            pendingHandsFreeEnable = false
            waitingForHandsFreeSettingsGrant = false
            viewModel.setWakeWord(true)
        } else {
            pendingHandsFreeEnable = true
            waitingForHandsFreeSettingsGrant = false
            wakeWordPermissionRequest.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun connectGmail() {
        viewModel.beginGmailConnection()
        gmailAuthorizationClient.authorize(gmailAuthorizationRequest)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent == null) {
                        viewModel.gmailAuthorizationFailed("Google requested an authorization step but did not provide it. Try again.")
                    } else {
                        gmailAuthorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                        )
                    }
                } else {
                    viewModel.saveGmailAuthorization(authorization.accessToken.orEmpty(), authorization.grantedScopes)
                }
            }
            .addOnFailureListener { error ->
                viewModel.gmailAuthorizationFailed(
                    error.message ?: "Could not start Google authorization. Check Google Play services and the app's OAuth setup.",
                )
            }
    }

    fun connectGmailSend() {
        viewModel.beginGmailSendConnection()
        gmailAuthorizationClient.authorize(gmailSendAuthorizationRequest)
            .addOnSuccessListener { authorization ->
                if (authorization.hasResolution()) {
                    val pendingIntent = authorization.pendingIntent
                    if (pendingIntent == null) {
                        viewModel.gmailSendAuthorizationFailed("Google requested an authorization step but did not provide it. Try again.")
                    } else {
                        gmailSendAuthorizationLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                        )
                    }
                } else {
                    viewModel.saveGmailSendAuthorization(authorization.accessToken.orEmpty(), authorization.grantedScopes)
                }
            }
            .addOnFailureListener { error ->
                viewModel.gmailSendAuthorizationFailed(
                    error.message ?: "Could not start Google Gmail send authorization. Check Google Play services and the app's OAuth setup.",
                )
            }
    }

    fun disconnectGmail() {
        val request = RevokeAccessRequest.builder()
            .setScopes(listOf(Scope(SettingsRepository.GMAIL_READONLY_SCOPE)))
            .build()
        gmailAuthorizationClient.revokeAccess(request)
            .addOnCompleteListener { task -> viewModel.disconnectGmail(revoked = task.isSuccessful) }
    }

    fun disconnectGmailSend() {
        val request = RevokeAccessRequest.builder()
            .setScopes(listOf(Scope(SettingsRepository.GMAIL_SEND_SCOPE)))
            .build()
        gmailAuthorizationClient.revokeAccess(request)
            .addOnCompleteListener { task -> viewModel.disconnectGmailSend(revoked = task.isSuccessful) }
    }

    if (confirmClearLocalHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearLocalHistory = false },
            title = { Text("Clear chat and task history?") },
            text = { Text("This permanently deletes saved chat messages and agent task records from this phone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearLocalHistory = false
                        viewModel.clearLocalHistory()
                    },
                    enabled = !localHistory.clearing,
                ) { Text("Clear history") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearLocalHistory = false }) { Text("Cancel") }
            },
        )
    }

    if (showSpeechVoicePicker) {
        AlertDialog(
            onDismissRequest = { showSpeechVoicePicker = false },
            title = { Text("Choose Aura's voice") },
            text = {
                val voiceGroups = listOf(
                    "Phone default" to speechVoices.filter { it.id.isBlank() },
                    "Male voices" to speechVoices.filter { it.gender.equals("male", ignoreCase = true) && it.id.isNotBlank() },
                    "Female voices" to speechVoices.filter { it.gender.equals("female", ignoreCase = true) && it.id.isNotBlank() },
                    "Choose a Male/Female label" to speechVoices.filter {
                        it.id.isNotBlank() && !it.gender.equals("male", ignoreCase = true) && !it.gender.equals("female", ignoreCase = true)
                    },
                )
                val unlabeledVoiceCount = voiceGroups.last().second.size
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    item {
                        Text(
                            "Choose a Male or Female voice, or keep the phone default. Preview an unlabelled voice, then mark it Male or Female if your phone's engine did not identify it. Austrian male styles appear under Male after you save one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (elevenLabsUi.keyConfigured && !editingElevenLabsKey) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = viewModel::loadElevenLabsVoices,
                                    enabled = !elevenLabsUi.busy,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (elevenLabsUi.busy) "Loading voices…" else "Reload saved voices")
                                }
                                TextButton(
                                    onClick = { editingElevenLabsKey = true },
                                    enabled = !elevenLabsUi.busy,
                                ) { Text("Change key") }
                            }
                        }
                    }
                    if (!elevenLabsUi.keyConfigured || editingElevenLabsKey) {
                        item {
                            Column {
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = elevenLabsUi.apiKeyDraft,
                                    onValueChange = viewModel::onElevenLabsApiKeyChange,
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text("ElevenLabs API key") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                )
                                Text(
                                    "Paste the key here, then save it and load your voices. Aura stores it encrypted on this phone.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = { viewModel.loadElevenLabsVoices() },
                                    enabled = !elevenLabsUi.busy && elevenLabsUi.apiKeyDraft.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (elevenLabsUi.busy) "Loading voices…" else "Save key & load voices")
                                }
                                if (elevenLabsUi.keyConfigured && editingElevenLabsKey) {
                                    TextButton(onClick = {
                                        viewModel.onElevenLabsApiKeyChange("")
                                        editingElevenLabsKey = false
                                    }) { Text("Cancel") }
                                }
                            }
                        }
                    }
                    item {
                        Text(
                            "Male voices · Austrian German",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                        )
                        Text(
                            "Choose a voice style. These are designs, not voices already installed on the phone. Add your ElevenLabs key here to create samples; saved voices appear in Male voices and can be selected there.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(AustrianVoiceDesignStyle.entries, key = { "austrian-style:${it.id}" }) { style ->
                        val selected = style.id == settings.austrianVoiceDesignStyleId
                        OutlinedButton(
                            onClick = { viewModel.setAustrianVoiceDesignStyle(style.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                (if (selected) "Selected · " else "") +
                                    "Male · Austrian German · ${style.label}",
                            )
                        }
                    }
                    item {
                        val selectedStyle = AustrianVoiceDesignStyle.fromId(settings.austrianVoiceDesignStyleId)
                        Button(
                            onClick = { viewModel.designAustrianDeepMaleVoice(selectedStyle) },
                            enabled = !elevenLabsUi.busy && previewingVoiceId == null &&
                                (elevenLabsUi.keyConfigured || elevenLabsUi.apiKeyDraft.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                if (elevenLabsUi.busy) "Creating voice options…"
                                else "Create 3 ${selectedStyle.label} male samples",
                            )
                        }
                    }
                    item {
                        Text(
                            "Save the Austrian voice you already chose. This adds the existing preview to ElevenLabs without generating more samples.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = viewModel::saveSelectedAustrianPreview3,
                            enabled = !elevenLabsUi.busy && previewingVoiceId == null &&
                                (elevenLabsUi.keyConfigured || elevenLabsUi.apiKeyDraft.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (elevenLabsUi.busy) "Saving Option 3…" else "Save & select Austrian voice · Option 3")
                        }
                    }
                    elevenLabsUi.message?.let { message ->
                        item { Text(message, style = MaterialTheme.typography.bodySmall) }
                    }
                    if (speechVoices.isEmpty() && elevenLabsUi.designPreviews.isEmpty()) {
                        item {
                            Text(
                                if (elevenLabsUi.busy) "Loading phone and ElevenLabs voices…"
                                else "No voices are available yet. Check the phone's text-to-speech engine or load your ElevenLabs voices below.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    items(elevenLabsUi.designPreviews, key = { "design:${it.generatedVoiceId}" }) { preview ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text("Male voice · Austrian German · ${AustrianVoiceDesignStyle.fromId(preview.styleId).label} · Option ${preview.index}")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = { viewModel.previewDesignedVoice(preview) },
                                    enabled = !elevenLabsUi.busy && previewingVoiceId == null,
                                ) {
                                    Text(if (previewingVoiceId == "voice-design:${preview.generatedVoiceId}") "Playing" else "Preview")
                                }
                                TextButton(
                                    onClick = { viewModel.saveDesignedVoice(preview) },
                                    enabled = !elevenLabsUi.busy && previewingVoiceId == null,
                                ) { Text("Save & select") }
                            }
                        }
                    }
                    voiceGroups.forEach { (groupLabel, groupVoices) ->
                        if (groupVoices.isNotEmpty()) {
                            item(key = "voice-group:$groupLabel") {
                                Text(
                                    groupLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                                )
                            }
                            items(groupVoices, key = { it.id }) { voice ->
                                Column(Modifier.fillMaxWidth()) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (voice.id == settings.speechVoiceId) "Selected · ${voice.label}"
                                                else voice.label,
                                            )
                                        },
                                        enabled = previewingVoiceId == null,
                                        onClick = {
                                            viewModel.setSpeechVoice(voice.id)
                                            showSpeechVoicePicker = false
                                        },
                                        trailingIcon = {
                                            TextButton(
                                                onClick = { viewModel.previewSpeechVoice(voice.id) },
                                                enabled = previewingVoiceId == null,
                                            ) {
                                                Text(if (previewingVoiceId == voice.id) "Playing" else "Preview")
                                            }
                                        },
                                    )
                                    val hasGender = voice.gender.equals("male", ignoreCase = true) ||
                                        voice.gender.equals("female", ignoreCase = true)
                                    if (voice.id.isNotBlank() && !hasGender) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            TextButton(
                                                onClick = { viewModel.setSpeechVoiceGenderOverride(voice.id, "male") },
                                                enabled = !elevenLabsUi.busy,
                                            ) { Text("Label Male") }
                                            TextButton(
                                                onClick = { viewModel.setSpeechVoiceGenderOverride(voice.id, "female") },
                                                enabled = !elevenLabsUi.busy,
                                            ) { Text("Label Female") }
                                        }
                                    } else if (speechVoiceGenderOverrides.containsKey(voice.id)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            TextButton(
                                                onClick = { viewModel.setSpeechVoiceGenderOverride(voice.id, null) },
                                                enabled = !elevenLabsUi.busy,
                                            ) { Text("Use engine label") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (unlabeledVoiceCount > 0) {
                        item(key = "voice-gender-note") {
                            Text(
                                "$unlabeledVoiceCount voice${if (unlabeledVoiceCount == 1) " has" else "s have"} no gender information from the phone’s speech engine. Preview one, then use Label Male or Label Female to move it into the right group.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeechVoicePicker = false }) { Text("Close") }
            },
        )
    }

    if (showCloudModelPicker) {
        AlertDialog(
            onDismissRequest = { showCloudModelPicker = false },
            title = { Text("Choose a cloud model") },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        "Choose a model ID from your configured provider. Selecting one only fills the Settings form; it does not send a chat request.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = cloudModelSearch,
                        onValueChange = { cloudModelSearch = it },
                        label = { Text("Search models") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    if (conn.loadingCloudModels) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(8.dp))
                            Text("Loading models…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    conn.cloudModelsMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!conn.loadingCloudModels && conn.cloudModels.isNotEmpty()) {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                            items(visibleCloudModels, key = { it.id }) { model ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(model.name, style = MaterialTheme.typography.bodyMedium)
                                            if (model.id != model.name) {
                                                Text(model.id, style = MaterialTheme.typography.labelSmall, color = TextFaint)
                                            }
                                        }
                                    },
                                    onClick = {
                                        viewModel.onCloudModelChange(model.id)
                                        showCloudModelPicker = false
                                    },
                                )
                            }
                            if (visibleCloudModels.isEmpty()) {
                                item { Text("No models match that search.", Modifier.padding(12.dp)) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCloudModelPicker = false }) { Text("Done") }
            },
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Section("AI provider") {
                    Text(
                        "Currently using ${when (settings.aiProvider) {
                            com.aura.ai.data.settings.AiProvider.OLLAMA -> "local Ollama"
                            com.aura.ai.data.settings.AiProvider.OLLAMA_CLOUD -> "Ollama Gemma 4 Cloud"
                            com.aura.ai.data.settings.AiProvider.OPENAI_COMPATIBLE -> if (settings.cloudBaseUrl.contains("openrouter.ai", ignoreCase = true)) "OpenRouter" else "your configured cloud service"
                        }}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = viewModel::useOllama,
                        enabled = settings.aiProvider != com.aura.ai.data.settings.AiProvider.OLLAMA,
                    ) { Text("Use local Ollama") }
                    ToggleRow(
                        "Automatic model fallback",
                        "If the selected model cannot answer, Aura tries other configured models. A hosted fallback sends the request to that provider and may be billed; Aura only uses API keys already saved in Settings.",
                        settings.automaticProviderFallback,
                        viewModel::setAutomaticProviderFallback,
                    )
                }
            }

            item {
                Section("Ollama Gemma 4 Cloud") {
                    Text(
                        "Run Gemma 4 through Ollama’s hosted cloud service. Enter an Ollama API key; it is stored encrypted on this phone. Cloud usage may be billed by Ollama.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = conn.ollamaCloudModelDraft,
                        onValueChange = viewModel::onOllamaCloudModelChange,
                        label = { Text("Ollama Cloud model") },
                        placeholder = { Text("gemma4:31b") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = conn.ollamaCloudKeyDraft,
                        onValueChange = viewModel::onOllamaCloudKeyChange,
                        label = { Text(if (conn.ollamaCloudKeyConfigured) "Ollama API key (saved; enter to replace)" else "Ollama API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = viewModel::saveAndUseOllamaCloud, enabled = !conn.savingOllamaCloud) {
                        Text(if (conn.savingOllamaCloud) "Saving…" else "Use Gemma 4 Cloud")
                    }
                    conn.ollamaCloudMessage?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Section("Cloud model (OpenAI-compatible)") {
                    Text(
                        "OpenRouter is prefilled so requests use a cloud model instead of slowing down your PC. Enter the exact model ID from OpenRouter and your API key. Other OpenAI-compatible providers also work if you change the base URL. Usage may be billed; the key is stored encrypted on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = conn.cloudUrlDraft,
                        onValueChange = viewModel::onCloudUrlChange,
                        label = { Text("Provider base URL") },
                        placeholder = { Text("https://openrouter.ai/api/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = conn.cloudKeyDraft,
                        onValueChange = viewModel::onCloudKeyChange,
                        label = { Text(if (conn.cloudKeyConfigured) "API key (saved; enter to replace)" else "API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            cloudModelSearch = ""
                            showCloudModelPicker = true
                            viewModel.discoverCloudModels()
                        },
                        enabled = !conn.loadingCloudModels && (conn.cloudKeyConfigured || conn.cloudKeyDraft.isNotBlank()),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (conn.loadingCloudModels) "Loading models…" else "Browse provider models")
                    }
                    conn.cloudModelsMessage?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Enter the API key first to browse. If the provider has no model list, type its model ID below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = conn.cloudModelDraft,
                        onValueChange = viewModel::onCloudModelChange,
                        label = { Text("Model ID") },
                        placeholder = { Text("Choose a model or enter its exact ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = viewModel::saveAndUseCloud, enabled = !conn.savingCloud) {
                        Text(if (conn.savingCloud) "Saving…" else "Save & use cloud model")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = viewModel::testSavedCloudConnection,
                        enabled = conn.cloudKeyConfigured && settings.cloudModel.isNotBlank() && !conn.testingCloud,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (conn.testingCloud) "Testing saved setup…" else "Test saved cloud setup")
                    }
                    Text(
                        "Sends a short test prompt to your saved provider and model. Provider usage charges may apply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    conn.cloudMessage?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Section("Gmail inbox (read-only)") {
                    Text(
                        "Connect Gmail through Google's own account and consent screen. Aura requests read-only inbox access; the OAuth token is encrypted on this phone and never sent to your AI model. When you ask Aura to read or summarize messages, the selected AI provider receives their text. Access can expire and be reconnected here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Google Cloud setup: enable Gmail API and create an Android OAuth client with the package and SHA-1 below. If the consent screen is in testing mode, add your Google account as a test user.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Package: ${conn.gmailPackageName}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                "SHA-1: ${conn.gmailSigningSha1 ?: "Unavailable"}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = ::connectGmail, enabled = !conn.connectingGmail) {
                            Text(if (conn.connectingGmail) "Connecting…" else if (conn.gmailAccessConfigured) "Refresh Gmail access" else "Connect Gmail")
                        }
                        if (conn.gmailAccessConfigured) {
                            OutlinedButton(onClick = ::disconnectGmail) { Text("Disconnect") }
                        }
                    }
                    conn.gmailMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Section("Send email through Gmail") {
                    Text(
                        "This is a separate, optional Google permission from inbox reading. When you explicitly ask Aura to send an email and provide the recipient and message, Aura can send it through Gmail without opening another mail app. Email content is sent directly to Gmail; Google may require additional OAuth consent-screen setup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = ::connectGmailSend, enabled = !conn.connectingGmailSend) {
                            Text(if (conn.connectingGmailSend) "Connecting…" else if (conn.gmailSendAccessConfigured) "Refresh send access" else "Enable Gmail sending")
                        }
                        if (conn.gmailSendAccessConfigured) {
                            OutlinedButton(onClick = ::disconnectGmailSend) { Text("Disable sending") }
                        }
                    }
                    conn.gmailSendMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Section("GitHub and Lovable-synced projects") {
                    Text(
                        "Connect a GitHub fine-grained personal access token to let T1000 access private repositories and start their GitHub Actions workflows. For Lovable projects, connect the project to GitHub in Lovable first, then use that synced repository here. The token stays encrypted on this phone and is never sent to the AI model.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = conn.githubRepositoryDraft,
                        onValueChange = viewModel::onGitHubRepositoryChange,
                        label = { Text("Business repository (owner/name)") },
                        placeholder = { Text("acme/business-app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = viewModel::saveGitHubRepository) { Text("Save business repository") }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = conn.githubTokenDraft,
                        onValueChange = viewModel::onGitHubTokenChange,
                        label = { Text(if (conn.githubTokenConfigured) "GitHub token saved (enter to replace)" else "GitHub fine-grained token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = viewModel::connectGitHub, enabled = !conn.connectingGitHub) {
                            Text(if (conn.connectingGitHub) "Connecting…" else "Connect GitHub")
                        }
                        if (conn.githubTokenConfigured) {
                            OutlinedButton(onClick = viewModel::disconnectGitHub) { Text("Disconnect") }
                        }
                    }
                    conn.githubConnectedAs?.let { Text("Account: @$it", style = MaterialTheme.typography.bodySmall) }
                    conn.githubMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Section("Ollama connection") {
                    Text(
                        "This is the PC's Ollama server address, not a model-folder path; model files stay on the PC. " +
                            "Current address: ${conn.urlDraft}. Standard Ollama uses port 11434; Aura's paired-PC helper can use port 11435. " +
                            "If the saved port is unavailable, Aura checks the other port and remembers a server that lists your model. Keep the phone and PC on the same Wi-Fi and use the PC's private IP. " +
                            "0.0.0.0 is only a server listen address, not a destination. When away from home, use the PC's private VPN address. 10.0.2.2 is only for an Android emulator.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    ToggleRow(
                        "Use ADB tunnel",
                        "For a PC that keeps Ollama private on itself: run connect_phone_ollama.ps1 on the PC while this phone is connected to ADB. It creates a private loopback bridge on port 11436; Aura uses 127.0.0.1 through that tunnel. Reconnect after ADB disconnects or a restart.",
                        conn.adbTunnelEnabled,
                        viewModel::setAdbTunnel,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = viewModel::startLocalOllamaOnPairedPc,
                        enabled = conn.windowsAgentTokenConfigured && !conn.startingLocalOllama &&
                            !conn.testing && !conn.discovering && conn.pullingModel == null && !conn.testingLocalModelReply,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (conn.startingLocalOllama) "Starting local server…" else "Start local server on paired PC")
                    }
                    Text(
                        if (conn.windowsAgentTokenConfigured) {
                            "Opens a visible PC window for phone access. It leaves port 11434 running and does not load a model until you chat or test."
                        } else {
                            "Pair this phone with Aura on the PC below to enable the one-tap local server action."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = conn.urlDraft,
                        onValueChange = viewModel::onUrlDraftChange,
                        label = { Text("PC Ollama address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !conn.testingLocalModelReply,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = viewModel::saveUrlAndTest, enabled = !conn.testing && !conn.testingLocalModelReply) {
                            Text(if (conn.testing) "Testing…" else "Connect & test")
                        }
                        Spacer(Modifier.size(12.dp))
                        when (conn.connected) {
                            true -> StatusPill("ONLINE", MintAccent)
                            false -> StatusPill("OFFLINE", RoseError)
                            null -> Unit
                        }
                    }
                    conn.message?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (conn.connected == false) RoseError else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    ToggleRow(
                        "Keep the PC model warm for 10 minutes",
                        "Faster follow-up replies. Hands-free also keeps the local model ready for 10 minutes after each answer, then Ollama unloads it. This uses PC memory while it stays loaded.",
                        settings.ollamaModelKeptWarm,
                        viewModel::setOllamaModelKeptWarm,
                    )
                }
            }

            item {
                Section("Model") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Installed models",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = viewModel::discoverModels,
                            enabled = !conn.discovering && conn.pullingModel == null && !conn.testingLocalModelReply,
                        ) {
                            Text(if (conn.discovering) "Scanning…" else "Refresh")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tap an installed model to make it Aura's active local chat model.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (conn.models.isEmpty()) {
                        val localStatusMessage = when {
                            conn.discovering -> "Checking the PC's Ollama server for installed models…"
                            conn.connected == false -> "Aura can't reach the PC's Ollama server yet. Check the address, Wi-Fi, and that Ollama is running on the PC, then tap Connect & test."
                            conn.connected == true -> OllamaEmptyModelListMessagePolicy.modelSectionHint()
                            else -> "Connect & test to check the PC's Ollama server and load its models. The phone connects to the PC; it does not store the model itself."
                        }
                        Text(
                            localStatusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextFaint,
                        )
                    } else {
                        conn.models.forEach { model ->
                            ModelRow(
                                model = model,
                                selected = model.name == settings.selectedModel,
                                onClick = { viewModel.selectLocalModel(model.name) },
                            )
                        }
                        OllamaLocalChatStatusPolicy.message(
                            provider = settings.aiProvider,
                            models = conn.models,
                            selectedModel = settings.selectedModel,
                        )?.let { status ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                status,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (settings.aiProvider != com.aura.ai.data.settings.AiProvider.OLLAMA) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Aura is still using a cloud provider. Switch to local Ollama to run chat on this PC.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = viewModel::useOllama,
                                enabled = !conn.testing && !conn.discovering && conn.pullingModel == null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (conn.testing) "Connecting to Local PC…" else "Use local Ollama for chat")
                            }
                        }
                    }
                    OllamaSavedModelDisplayPolicy
                        .savedModelNotListed(settings.selectedModel, conn.models)
                        ?.let { savedModel ->
                            Spacer(Modifier.height(8.dp))
                            val savedModelMessage = when (conn.connected) {
                                false -> "Saved selection: $savedModel. Model files stay on the PC; Aura can't verify this model while Ollama is offline. Reconnect and refresh before downloading another copy."
                                true -> "Saved selection: $savedModel. The PC's current model list doesn't include it. Check which model folder this Ollama server uses before downloading again."
                                null -> "Saved selection: $savedModel. Connect to Ollama to verify it before downloading another copy."
                            }
                            Text(
                                savedModelMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    OutlinedButton(
                        onClick = viewModel::testSelectedLocalModelReply,
                        enabled = !conn.testingLocalModelReply && !conn.testing && !conn.discovering &&
                            conn.connected == true && conn.models.any { it.name == settings.selectedModel },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (conn.testingLocalModelReply) "Testing selected model…" else "Test selected model reply")
                    }
                    Text(
                        "Sends a tiny prompt directly to the selected local model. It does not add a chat or use cloud credits, and asks Ollama to unload the model after the test.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    conn.localModelReplyTestMessage?.let { message ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (conn.localModelReplyTestIsError) RoseError else MintAccent,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (!showLocalModelInstall && conn.pullingModel == null) {
                        TextButton(onClick = { showLocalModelInstall = true }) {
                            Text("Install another model on the PC")
                        }
                    }
                    if (showLocalModelInstall || conn.pullingModel != null) {
                        OutlinedTextField(
                            value = conn.modelPullDraft,
                            onValueChange = viewModel::onModelPullDraftChange,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Ollama model name") },
                            supportingText = { Text("For example: qwen3:1.7b") },
                            singleLine = true,
                            enabled = conn.pullingModel == null,
                        )
                        Text(
                            "Downloads the model to your PC and uses its storage and internet data. The download begins only when you tap the button.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (conn.pullingModel == null) {
                            Button(
                                onClick = viewModel::pullModelToPc,
                                enabled = conn.connected == true,
                            ) { Text("Download to PC") }
                        } else {
                            Text(
                                "Downloading ${conn.pullingModel} on the PC: ${conn.modelPullStatus ?: "Starting…"}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            val totalBytes = conn.modelPullTotalBytes
                            if (totalBytes > 0L) {
                                val fraction = (conn.modelPullCompletedBytes.toDouble() / totalBytes.toDouble())
                                    .toFloat()
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    "${conn.modelPullCompletedBytes / BYTES_PER_MEGABYTE} MB of ${totalBytes / BYTES_PER_MEGABYTE} MB",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            TextButton(onClick = viewModel::cancelModelPull) { Text("Cancel download") }
                        }
                        conn.modelPullMessage?.let { message ->
                            Text(
                                message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (conn.modelPullMessageIsError) RoseError else MintAccent,
                            )
                        }
                    } else {
                        conn.modelPullMessage?.let { message ->
                            Text(
                                message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (conn.modelPullMessageIsError) RoseError else MintAccent,
                            )
                        }
                    }
                }
            }

            item {
                Section("Inference") {
                    LabeledSlider(
                        label = "Temperature",
                        value = settings.temperature,
                        valueLabel = "%.2f".format(settings.temperature / 100.0),
                        range = 0..100,
                        onChange = viewModel::setTemperature,
                    )
                    Spacer(Modifier.height(16.dp))
                    LabeledSlider(
                        label = "Request timeout",
                        value = settings.requestTimeoutSeconds,
                        valueLabel = "${settings.requestTimeoutSeconds}s",
                        range = 10..600,
                        onChange = viewModel::setTimeout,
                    )
                }
            }

            item {
                Section("Local history") {
                    Text(
                        "${localHistory.chatMessageCount} chat messages and ${localHistory.taskRunCount} agent task records are stored on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Task records older than 30 days are removed the next time T1000 saves a task record. You can clear both histories at any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { confirmClearLocalHistory = true },
                        enabled = !localHistory.clearing && (localHistory.chatMessageCount > 0 || localHistory.taskRunCount > 0),
                    ) { Text(if (localHistory.clearing) "Clearing…" else "Clear chat and task history") }
                    localHistory.message?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Section("Windows desktop agent") {
                    Text(
                        "Pair Aura with a Windows PC on the same private Wi-Fi network. In the PC app, create a pairing code, then enter the PC's Wi-Fi IPv4 address, port, and code here. The code is stored encrypted on this phone and stays valid while Aura runs on the PC; re-pair after restarting the PC app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = conn.windowsAgentHostDraft,
                        onValueChange = viewModel::onWindowsAgentHostChange,
                        label = { Text("PC Wi-Fi IPv4 address") },
                        placeholder = { Text("For example: 192.168.1.20") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = conn.windowsAgentPortDraft,
                        onValueChange = viewModel::onWindowsAgentPortChange,
                        label = { Text("PC agent port") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = conn.windowsAgentTokenDraft,
                        onValueChange = viewModel::onWindowsAgentTokenChange,
                        label = { Text("PC pairing code") },
                        placeholder = { Text(if (conn.windowsAgentTokenConfigured) "Leave blank to use the saved code" else "Paste the code from the PC app") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = viewModel::testWindowsAgentConnection, enabled = !conn.testingWindowsAgent) {
                            Text(if (conn.testingWindowsAgent) "Connecting…" else "Save and test")
                        }
                        if (conn.windowsAgentTokenConfigured) {
                            OutlinedButton(onClick = viewModel::disconnectWindowsAgent, enabled = !conn.testingWindowsAgent) {
                                Text("Unpair")
                            }
                        }
                    }
                    conn.windowsAgentMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (it.startsWith("Connected")) MintAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Available actions: list apps/windows, open an app, focus a window, inspect visible control labels, and manually start Aura's fixed local Ollama helper from the button above. It cannot type, click, or run arbitrary shell commands. Android and PC must be on the same Wi-Fi; Windows Firewall may ask to allow Aura.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextFaint,
                    )
                }
            }

            item {
                Section("Reminders") {
                    Text(
                        if (reminderNotificationsEnabled) "Aura can show local reminder notifications. Android may delay delivery to save battery."
                        else "Notifications are off, so Aura cannot alert you when a reminder is due.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = ::requestReminderNotifications) {
                            Text("Enable notifications")
                        }
                        OutlinedButton(onClick = ::openReminderNotificationSettings) {
                            Text("Notification settings")
                        }
                    }
                }
            }

            item {
                Section("Behavior") {
                    ToggleRow("Autonomous mode", "Let T1000 run supported tools for clear requests. Trades from the Agent are Binance Demo only and require an explicit side, symbol, and positive quantity; live orders are not enabled.", settings.autonomyEnabled, viewModel::setAutonomy)
                    ToggleRow("Direct response mode", "Answer candidly, including on controversial or adult topics, and avoid unnecessary refusals or boilerplate. The selected AI provider still applies its own safety limits.", settings.directResponseMode, viewModel::setDirectResponseMode)
                    ToggleRow(
                        "Spoken replies",
                        if (settings.wakeWordEnabled) "Hands-free needs audible replies. Turn off the wake phrase before disabling speech."
                        else "Read answers aloud with text-to-speech.",
                        settings.voiceRepliesEnabled,
                        viewModel::setVoiceReplies,
                        enabled = !settings.wakeWordEnabled,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { showSpeechVoicePicker = true }) { Text("Choose voice") }
                        OutlinedButton(onClick = viewModel::previewSpeechVoice) { Text("Preview") }
                    }
                    OutlinedButton(
                        onClick = viewModel::applyDeepCinematicVoicePreset,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Try a deeper cinematic voice") }
                    val selectedVoice = speechVoices.firstOrNull { it.id == settings.speechVoiceId }
                    val usingElevenLabsVoice = settings.speechVoiceId.startsWith("elevenlabs:")
                    Text(
                        "Selected: ${SelectedVoiceStatusPolicy.describe(
                            selectedVoiceId = settings.speechVoiceId,
                            loadedVoiceLabel = selectedVoice?.label,
                            elevenLabsKeyConfigured = elevenLabsUi.keyConfigured,
                        )}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (usingElevenLabsVoice && selectedVoice == null && !elevenLabsUi.keyConfigured) {
                            RoseError
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    val rateRange = if (usingElevenLabsVoice) 70f..120f else 50f..150f
                    Text("Speaking speed: ${speechRate.coerceIn(rateRange.start, rateRange.endInclusive).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = speechRate.coerceIn(rateRange.start, rateRange.endInclusive),
                        onValueChange = { speechRate = it },
                        onValueChangeFinished = { viewModel.setSpeechRate(speechRate.roundToInt()) },
                        valueRange = rateRange,
                        steps = if (usingElevenLabsVoice) 9 else 19,
                    )
                    if (usingElevenLabsVoice) {
                        Text(
                            "The selected ElevenLabs voice sets pitch, accent and character; the speed control above adjusts Aura's pace. Phone voices have a separate pitch control below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text("Voice pitch: ${speechPitch.roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = speechPitch,
                            onValueChange = { speechPitch = it },
                            onValueChangeFinished = { viewModel.setSpeechPitch(speechPitch.roundToInt()) },
                            valueRange = 50f..150f,
                            steps = 19,
                        )
                    }
                    Text(
                        "Loaded ElevenLabs voices can speak Aura's replies on this phone. This does not create new cloned voices or music.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "The API key needs Voices read access to list your saved voices and Voice generation access to speak with one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = elevenLabsUi.apiKeyDraft,
                        onValueChange = viewModel::onElevenLabsApiKeyChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("ElevenLabs API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { viewModel.loadElevenLabsVoices() },
                            enabled = !elevenLabsUi.busy,
                        ) {
                            if (elevenLabsUi.busy) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(6.dp))
                            }
                            Text(if (elevenLabsUi.keyConfigured) "Refresh ElevenLabs voices" else "Save key & load voices")
                        }
                        if (elevenLabsUi.keyConfigured) {
                            TextButton(
                                onClick = viewModel::removeElevenLabsKey,
                                enabled = !elevenLabsUi.busy,
                            ) { Text("Remove key") }
                        }
                    }
                    if (elevenLabsUi.keyConfigured) {
                        Text(
                            "Key is stored encrypted on this phone. Spoken text is sent to ElevenLabs when this voice is selected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    elevenLabsUi.message?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (it.startsWith("Loaded ") || it.startsWith("The key worked")) MintAccent else RoseError,
                        )
                    }
                    speechError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = RoseError)
                    }
                    ToggleRow("\"Yo, yo, yo\" wake phrase", "Wake phrase detection runs on this device. Screen-off listening keeps the CPU awake and uses more battery. Your spoken request may be sent to the selected AI provider. After a phone restart, open Aura once to resume listening. Spoken replies must be on to hear answers.", settings.wakeWordEnabled, ::toggleWakeWord)
                    if (settings.wakeWordEnabled) {
                        Text(
                            WakeWordSettingsStatus.message(wakeVoiceState, wakeVoiceError),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (wakeVoiceState == VoiceState.ERROR || !wakeVoiceError.isNullOrBlank()) {
                                RoseError
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        if (WakeWordSettingsStatus.canResume(wakeVoiceState)) {
                            OutlinedButton(onClick = { viewModel.setWakeWord(true) }) {
                                Text("Resume listening")
                            }
                        }
                    }
                    Text(
                        "When enabled, Android keeps one quiet hands-free status notification. After a restart, open Aura once to resume the microphone listener.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (settings.wakeWordEnabled) {
                        Text(
                            if (batteryOptimizationIgnored) {
                                "Aura is allowed to ignore Android battery optimization. Your phone may still have separate background-app limits."
                            } else {
                                "Battery optimization can pause an already-running listener. Allow Aura in Android's battery-optimization settings to improve background reliability."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!batteryOptimizationIgnored) {
                            OutlinedButton(onClick = ::openBatteryOptimizationSettings) {
                                Text("Open battery settings")
                            }
                        }
                    }
                    if (WakeWordPermissionActionPolicy.shouldOfferSettings(
                            wakeWordEnabled = settings.wakeWordEnabled,
                            microphonePermissionGranted = microphonePermissionGranted,
                            microphonePermissionWasJustDenied = showWakeWordSettingsAction,
                        )
                    ) {
                        Text(
                            if (settings.wakeWordEnabled) {
                                "Wake phrase is enabled in Aura, but Android has denied microphone access. Restore microphone access to resume listening."
                            } else if (pendingHandsFreeEnable) {
                                "Allow microphone access in Android app settings. Aura will turn on hands-free when you return."
                            } else {
                                "Android denied microphone access. Allow it in app settings, then turn on the wake phrase."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseError,
                        )
                        OutlinedButton(onClick = {
                            waitingForHandsFreeSettingsGrant = pendingHandsFreeEnable
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                },
                            )
                        }) {
                            Text("Open Android app settings")
                        }
                    }
                    wakeWordMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private const val BYTES_PER_MEGABYTE = 1024L * 1024L

private fun isBatteryOptimizationIgnored(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) == true

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MintAccent)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun StatusPill(text: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.size(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun ModelRow(model: OllamaModel, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(model.name, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
            val meta = listOfNotNull(
                model.details?.parameterSize,
                model.details?.quantizationLevel,
                if (model.size > 0) "%.1f GB".format(model.size / 1e9) else null,
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.labelMedium, color = TextFaint)
            }
        }
        if (selected) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = MintAccent)
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Int, valueLabel: String, range: IntRange, onChange: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MintAccent)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheck: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = checked, onCheckedChange = onCheck, enabled = enabled)
    }
}
