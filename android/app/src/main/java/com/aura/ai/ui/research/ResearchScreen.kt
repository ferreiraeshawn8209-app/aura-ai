package com.aura.ai.ui.research

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.ai.T1000Application
import com.aura.ai.data.local.entity.ResearchGoalEntity
import com.aura.ai.data.local.entity.ResearchReportEntity
import com.aura.ai.research.DefaultLongevityResearchGoal
import com.aura.ai.research.DefaultWebsiteSeoGoal
import com.aura.ai.research.ResearchNotificationAccessAction
import com.aura.ai.research.ResearchNotificationAccessPolicy
import com.aura.ai.research.ResearchSource
import com.aura.ai.research.WebsiteSeoGoalPolicy
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResearchScreen(viewModel: ResearchViewModel = hiltViewModel()) {
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationAction by remember(context) { mutableStateOf(readResearchNotificationAction(context)) }
    var notificationPermissionDeclined by rememberSaveable { mutableStateOf(false) }
    val notificationPermissionRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationPermissionDeclined = !granted
        notificationAction = readResearchNotificationAction(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAction = readResearchNotificationAction(context)
                if (notificationAction == ResearchNotificationAccessAction.NONE) {
                    notificationPermissionDeclined = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openResearchNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, T1000Application.CHANNEL_RESEARCH)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
        }
        context.startActivity(intent)
    }

    val showNotificationPrompt = notificationAction != ResearchNotificationAccessAction.NONE
    val notificationCtaOpensSettings = notificationAction == ResearchNotificationAccessAction.OPEN_SETTINGS || notificationPermissionDeclined
    var topic by remember { mutableStateOf("") }
    var websiteUrl by remember { mutableStateOf(DefaultWebsiteSeoGoal.WEBSITE_URL) }
    var searchPhrase by remember { mutableStateOf(DefaultWebsiteSeoGoal.SEARCH_PHRASE) }
    val proposedSeoTopic = WebsiteSeoGoalPolicy.createTopic(websiteUrl, searchPhrase)
    val proposedGoalAlreadyExists = proposedSeoTopic != null && goals.any { it.topic == proposedSeoTopic }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text("Research") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            if (showNotificationPrompt) "Daily update notifications are off" else "Daily update notifications are on",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (showNotificationPrompt) {
                                "Research reports still appear here, but Android is blocking the alert when a daily update is ready."
                            } else {
                                "Aura can send a quiet alert when a daily research report is ready. Reports are always saved here."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (showNotificationPrompt) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    if (notificationCtaOpensSettings) {
                                        openResearchNotificationSettings()
                                    } else {
                                        notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (notificationCtaOpensSettings) "Open notification settings" else "Allow notifications")
                            }
                        }
                    }
                }
            }
            item {
                Text("Aura can revisit your topics daily using your selected model and save dated reports with source links. Cloud model runs may use paid API credits. Source cues help review pages but are not a trust score.", style = MaterialTheme.typography.bodyMedium)
            }
            item {
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Daily longevity research", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Aura adds a daily report on human longevity research the first time you open Aura while the phone is unlocked. It prioritizes published human results, trial records, and public-health sources; it separates completed results from ongoing trials and early research. It will not claim immortality has been achieved or give personal treatment instructions. You can pause or remove the task under Topics.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it.take(160) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Research topic") },
                    placeholder = { Text("For example: Android offline speech recognition") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.addGoal(topic); topic = "" },
                    enabled = topic.trim().length >= 3 && goals.size < ResearchViewModel.MAX_GOALS && goals.count { it.enabled } < ResearchViewModel.MAX_ACTIVE_GOALS,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add daily topic") }
                Text("Up to ${ResearchViewModel.MAX_ACTIVE_GOALS} active topics and ${ResearchViewModel.MAX_GOALS} saved topics. Reports are retained for 90 days.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Daily website SEO", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Aura adds a daily review for BeatKulture the first time you open Aura while your phone is unlocked. You can edit this suggestion for another site or search phrase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "The first review starts after setup, then runs about once a day when Android has internet. Each run uses Aura's selected model; cloud providers may use paid API credits. Reports include source links and suggested fixes for you to review. Aura does not publish site changes, and search positions vary, so nobody can promise #1.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = websiteUrl,
                            onValueChange = { websiteUrl = it.take(220) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Website URL") },
                            placeholder = { Text("https://your-business.com") },
                            singleLine = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchPhrase,
                            onValueChange = { searchPhrase = it.take(100) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Search phrase and area") },
                            placeholder = { Text("For example: wedding DJ Cape Town") },
                            singleLine = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.addWebsiteSeoGoal(websiteUrl, searchPhrase)
                                websiteUrl = ""
                                searchPhrase = ""
                            },
                            enabled = proposedSeoTopic != null &&
                                !proposedGoalAlreadyExists &&
                                goals.size < ResearchViewModel.MAX_GOALS &&
                                goals.count { it.enabled } < ResearchViewModel.MAX_ACTIVE_GOALS,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (proposedGoalAlreadyExists) "Already in your Topics" else "Add daily SEO task") }
                    }
                }
            }
            item { Text("Topics", style = MaterialTheme.typography.titleLarge) }
            if (goals.isEmpty()) item { Text("No research topics yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(goals, key = { "goal-${it.id}" }) { goal -> GoalCard(goal, viewModel) }
            item { Text("Saved reports", style = MaterialTheme.typography.titleLarge) }
            if (reports.isEmpty()) item { Text("Reports will appear here after a scheduled or manual run.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(reports, key = { "report-${it.id}" }) { report -> ReportCard(report, viewModel::approveReport) }
        }
    }
}

private fun readResearchNotificationAction(context: Context): ResearchNotificationAccessAction {
    val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val appNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val researchChannelEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(T1000Application.CHANNEL_RESEARCH)
            ?.importance != NotificationManager.IMPORTANCE_NONE
    } else {
        true
    }
    return ResearchNotificationAccessPolicy.action(
        runtimePermissionGranted = permissionGranted,
        appNotificationsEnabled = appNotificationsEnabled,
        researchChannelEnabled = researchChannelEnabled,
    )
}

@Composable
private fun GoalCard(goal: ResearchGoalEntity, viewModel: ResearchViewModel) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(displayResearchTopic(goal.topic), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = goal.enabled, onCheckedChange = { viewModel.setEnabled(goal, it) })
            }
            Text(if (goal.enabled) "First check starts now; then runs about daily with internet access." else "Paused", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            goal.lastRunAt?.let { Text("Last run: ${formatDate(it)}", style = MaterialTheme.typography.labelSmall) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.runNow(goal.id) }) { Text("Research now") }
                OutlinedButton(onClick = { viewModel.deleteGoal(goal.id) }) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun ReportCard(report: ResearchReportEntity, onApprove: (Long) -> Unit) {
    val uriHandler = LocalUriHandler.current
    val sources = remember(report.sourcesJson) {
        runCatching { Json.decodeFromString<List<ResearchSource>>(report.sourcesJson) }.getOrDefault(emptyList())
    }
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(displayResearchTopic(report.topic), style = MaterialTheme.typography.titleMedium)
            Text("${formatDate(report.createdAt)} · ${report.status}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (report.status == "COMPLETE") {
                if (report.reviewedAt == null) {
                    OutlinedButton(onClick = { onApprove(report.id) }, modifier = Modifier.padding(top = 6.dp)) {
                        Text("Approve for Aura")
                    }
                } else {
                    Text("Approved for relevant agent answers · ${formatDate(report.reviewedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            when (report.status) {
                "RUNNING" -> Text("Searching public sources and preparing the report…")
                "FAILED" -> Text(report.error ?: "Research failed.", color = MaterialTheme.colorScheme.error)
                else -> {
                    Text(report.summary, style = MaterialTheme.typography.bodyMedium)
                    if (report.findings.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(report.findings, style = MaterialTheme.typography.bodySmall)
                    }
                    if (sources.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Sources", style = MaterialTheme.typography.labelLarge)
                        sources.forEach { source ->
                            Text(
                                "${source.title} · retrieved ${formatDate(source.retrievedAt)}",
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            Text(source.url, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp).fillMaxWidth().clickable {
                                if (source.url.startsWith("https://", ignoreCase = true)) runCatching { uriHandler.openUri(source.url) }
                            })
                            source.author?.let { Text("Publisher-declared author: $it", style = MaterialTheme.typography.bodySmall) }
                            source.publishedAt?.let { Text("Publisher-declared date: $it", style = MaterialTheme.typography.bodySmall) }
                            source.lastModified?.let { Text("Last-modified cue: $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDate(timestamp: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))

private fun displayResearchTopic(topic: String): String =
    DefaultLongevityResearchGoal.displayTitle(topic) ?: WebsiteSeoGoalPolicy.displayTitle(topic)
