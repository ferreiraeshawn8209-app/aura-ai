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
import com.aura.ai.autonomy.AutonomousMissionViewModel
import com.aura.ai.data.local.entity.AutonomousObjectiveEntity
import com.aura.ai.data.local.entity.ResearchGoalEntity
import com.aura.ai.data.local.entity.ResearchReportEntity
import com.aura.ai.research.ChronosResearchGoal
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
fun ResearchScreen(
    viewModel: ResearchViewModel = hiltViewModel(),
    missionViewModel: AutonomousMissionViewModel = hiltViewModel(),
) {
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val missionDashboard by missionViewModel.dashboard.collectAsStateWithLifecycle()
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
                MissionDashboardCard(
                    dashboard = missionDashboard,
                    onPursueGoalChanged = missionViewModel::setPursueGoal,
                    onCurrentObjectiveReviewed = missionViewModel::markCurrentObjectiveReviewed,
                    onApproveObjective = missionViewModel::approveObjective,
                    onRetryWithFreshVerification = missionViewModel::retryWithFreshVerification,
                    onSaveSelfDevelopmentRepository = missionViewModel::setSelfDevelopmentRepository,
                )
            }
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
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("PROJECT CHRONOS research", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Add a topic that mentions CHRONOS, time travel, causality, closed timelike curves or clock measurement and Aura researches the physics of time. CHRONOS reads only configured physics, preprint and research-index hosts, labels every finding experimental, mathematical, plausible-unverified, speculative or contradicted, and withholds any claim that a time machine exists or that backwards time travel has been achieved. It is a research stream, not a build project.",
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

@Composable
private fun MissionDashboardCard(
    dashboard: com.aura.ai.autonomy.AutonomousMissionDashboard?,
    onPursueGoalChanged: (Boolean) -> Unit,
    onCurrentObjectiveReviewed: () -> Unit,
    onApproveObjective: (Long) -> Unit,
    onRetryWithFreshVerification: (Long) -> Unit,
    onSaveSelfDevelopmentRepository: (String) -> Unit,
) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Autonomous goal system", style = MaterialTheme.typography.titleLarge)
            if (dashboard == null) {
                Text("Loading the persistent master mission…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            Text("Master mission", style = MaterialTheme.typography.labelLarge)
            Text(dashboard.mission.mission, style = MaterialTheme.typography.bodyMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Pursue Goal", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (dashboard.mission.pursueEnabled) "Aura may run only safe, bounded mission work. Sensitive changes remain approval-only."
                        else "Paused. The queue and history remain saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = dashboard.mission.pursueEnabled, onCheckedChange = onPursueGoalChanged)
            }
            Text("Current activity", style = MaterialTheme.typography.labelLarge)
            Text(dashboard.mission.currentActivity, style = MaterialTheme.typography.bodyMedium)
            Text("Current active objective", style = MaterialTheme.typography.labelLarge)
            dashboard.active?.let { objective ->
                ObjectiveSummary(objective)
                if (!objective.requiresOwnerApproval) {
                    OutlinedButton(onClick = onCurrentObjectiveReviewed, modifier = Modifier.fillMaxWidth()) {
                        Text("Mark reviewed and generate next objective")
                    }
                } else {
                    Text("This objective needs your approval before any code, permission, or production action.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (objective.evidence.isNotBlank()) {
                    Text(objective.evidence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } ?: Text("No active objective yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Next automatically generated objective", style = MaterialTheme.typography.labelLarge)
            Text(dashboard.nextGeneratedObjective, style = MaterialTheme.typography.bodyMedium)
            Text("Research progress", style = MaterialTheme.typography.labelLarge)
            Text(dashboard.researchProgress, style = MaterialTheme.typography.bodySmall)
            Text("Learning progress", style = MaterialTheme.typography.labelLarge)
            Text(dashboard.learningProgress, style = MaterialTheme.typography.bodySmall)
            Text("Self-development progress", style = MaterialTheme.typography.labelLarge)
            Text(dashboard.selfDevelopmentProgress, style = MaterialTheme.typography.bodySmall)
            Text("Durable activity log", style = MaterialTheme.typography.labelLarge)
            if (dashboard.activity.isEmpty()) {
                Text("No activity recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dashboard.activity.take(6).forEach { entry ->
                    Text("${entry.kind.lowercase()}: ${entry.message}", style = MaterialTheme.typography.bodySmall)
                    if (entry.detail.isNotBlank()) {
                        Text(
                            entry.detail.take(240),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            SelfDevelopmentTargetEditor(
                savedTarget = dashboard.selfDevelopmentTarget,
                onSave = onSaveSelfDevelopmentRepository,
            )
            Text("Task queue (${dashboard.queue.size})", style = MaterialTheme.typography.labelLarge)
            if (dashboard.queue.isEmpty()) {
                Text("No queued objective.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dashboard.queue.take(5).forEach { objective ->
                    ObjectiveSummary(objective)
                    if (objective.requiresOwnerApproval && objective.status == "AWAITING_APPROVAL") {
                        OutlinedButton(
                            onClick = { onApproveObjective(objective.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Approve isolated build and test") }
                    }
                }
            }
            Text("Blocked objectives (${dashboard.blocked.size})", style = MaterialTheme.typography.labelLarge)
            if (dashboard.blocked.isEmpty()) {
                Text("No blocked objective.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dashboard.blocked.take(3).forEach { objective ->
                    ObjectiveSummary(objective)
                    // The proposal is the plan for this blocked objective; until now it was only
                    // readable in the activity log, where the owner could not act on it.
                    val proposal = dashboard.blockedProposals[objective.id]
                    if (proposal == null) {
                        Text(
                            "No implementation proposal was recorded for this objective.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        ImplementationProposalCard(proposal)
                    }
                    if (objective.category == "SELF_DEVELOPMENT") {
                        OutlinedButton(
                            onClick = { onRetryWithFreshVerification(objective.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Verify again with a fresh CI run") }
                    }
                }
            }
            Text("Completed objectives (${dashboard.completed.size})", style = MaterialTheme.typography.labelLarge)
            if (dashboard.completed.isEmpty()) {
                Text("Completed objectives will stay here with their evidence.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                dashboard.completed.take(3).forEach { objective -> ObjectiveSummary(objective) }
            }
        }
    }
}

/**
 * The recorded plan for one blocked objective. It is a proposal, not a result: the text says
 * Aura has not made the change and that the existing pipeline must still produce a real test
 * and build result, so the card never reads as a fix that already happened.
 */
@Composable
private fun ImplementationProposalCard(proposal: String) {
    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Implementation proposal · not applied", style = MaterialTheme.typography.labelLarge)
            Text(proposal, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SelfDevelopmentTargetEditor(savedTarget: String, onSave: (String) -> Unit) {
    var target by remember(savedTarget) { mutableStateOf(savedTarget) }
    Text("Self-development workspace", style = MaterialTheme.typography.labelLarge)
    OutlinedTextField(
        value = target,
        onValueChange = { target = it },
        label = { Text("GitHub owner/repository") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        "Aura only builds and tests on an isolated aura/self-dev branch after you approve an objective. Nothing is merged or deployed automatically.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedButton(onClick = { onSave(target) }, modifier = Modifier.fillMaxWidth()) {
        Text("Save workspace")
    }
}

@Composable
private fun ObjectiveSummary(objective: AutonomousObjectiveEntity) {
    Column(Modifier.fillMaxWidth()) {
        Text(objective.title, style = MaterialTheme.typography.bodyMedium)
        val status = if (objective.requiresOwnerApproval && objective.status == "QUEUED") "Approval required" else objective.status.lowercase()
        Text("${objective.category.lowercase()} · ${objective.priority.lowercase()} · $status", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (objective.evidence.isNotBlank() && objective.status in setOf("COMPLETED", "BLOCKED")) {
            Text(objective.evidence, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    ChronosResearchGoal.displayTitle(topic)
        ?: DefaultLongevityResearchGoal.displayTitle(topic)
        ?: WebsiteSeoGoalPolicy.displayTitle(topic)
