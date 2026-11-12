package com.aura.ai.ui.access

import android.Manifest
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aura.ai.communications.CommunicationNotificationListener

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantAccessScreen(viewModel: AssistantAccessViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewCount by viewModel.previewCount.collectAsStateWithLifecycle()
    var callAllowed by remember { mutableStateOf(false) }
    var smsAllowed by remember { mutableStateOf(false) }
    var contactsAllowed by remember { mutableStateOf(false) }
    var cameraAllowed by remember { mutableStateOf(false) }
    var microphoneAllowed by remember { mutableStateOf(false) }
    var notificationsAllowed by remember { mutableStateOf(false) }
    var notificationAccess by remember { mutableStateOf(false) }

    fun refresh() {
        callAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        smsAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        contactsAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        cameraAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        microphoneAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notificationPermissionAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        notificationsAllowed = notificationPermissionAllowed && NotificationManagerCompat.from(context).areNotificationsEnabled()
        val componentName = ComponentName(context, CommunicationNotificationListener::class.java).flattenToString()
        notificationAccess = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            .orEmpty().split(':').any { it.equals(componentName, ignoreCase = true) }
        viewModel.refreshPreviews()
    }

    DisposableEffect(lifecycleOwner) {
        refresh()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
    val microphoneRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val cameraRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun enableNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Assistant access") }) }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Choose which phone actions Aura may perform. Android asks once for each access; you can change it later in system settings.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Phone calls: ${if (callAllowed) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Text("SMS sending: ${if (smsAllowed) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Text("Saved contact lookup: ${if (contactsAllowed) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Button(
                onClick = { permissionRequest.launch(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS)) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Set up calls, SMS and contacts") }
            Text("Microphone for wake phrase and dictation: ${if (microphoneAllowed) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Text(
                "Microphone access lets Aura listen for the wake phrase or record dictation. Spoken requests may be sent to the AI provider selected in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    if (microphoneAllowed) openAppSettings()
                    else microphoneRequest.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (microphoneAllowed) "Manage microphone access" else "Enable microphone access") }
            Text("Reminder and wake notifications: ${if (notificationsAllowed) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Text(
                "Aura needs notifications to alert you when a reminder is due and to show the wake-listener status.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = ::enableNotifications, modifier = Modifier.fillMaxWidth()) {
                Text(if (notificationsAllowed) "Manage notification settings" else "Enable notifications")
            }
            Text("Flashlight control: ${if (cameraAllowed) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Text(
                "Android uses its Camera permission to switch the phone's flashlight LED. Aura uses this permission only for flashlight on/off; it does not open the camera or capture photos or video.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    if (cameraAllowed) openAppSettings()
                    else cameraRequest.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (cameraAllowed) "Manage flashlight access" else "Enable flashlight access") }
            Button(
                onClick = ::openAppSettings,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Open Android app permissions") }
            Text("Message and email previews: ${if (notificationAccess) "enabled" else "off"}", style = MaterialTheme.typography.titleMedium)
            Button(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (notificationAccess) "Manage notification access" else "Enable message preview access") }
            Text("Saved previews on this phone: $previewCount", style = MaterialTheme.typography.bodyMedium)
            if (previewCount > 0) {
                Button(onClick = viewModel::clearPreviews, modifier = Modifier.fillMaxWidth()) { Text("Clear saved previews") }
            }
            Text(
                "Android notification access lets Aura inspect notification contents. Aura saves only message and email notifications, up to 50 previews for 30 days, on this phone. When you ask Aura to read or summarize them, their text is sent to the AI provider selected in Settings. Choose a local model for local processing, or clear the saved previews any time. These are notification snippets, not full inbox history. Email inbox access still needs a separate account connection.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Aura only starts a call or sends a text when you explicitly ask and provide the exact phone number or saved contact name. A successful send means Android accepted the message; it does not prove carrier delivery.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "If you ask Aura to call or text a saved contact by name, Android Contacts access is used only to resolve that name to a phone number. If there are multiple matches or phone numbers, Aura asks you which one to use.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
