package com.aura.ai.ui.skills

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.ai.data.local.entity.SkillEntity
import com.aura.ai.data.local.entity.SkillStatus
import com.aura.ai.ui.theme.AmberWarn
import com.aura.ai.ui.theme.MintAccent
import com.aura.ai.ui.theme.RoseError
import com.aura.ai.ui.theme.TextFaint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsScreen(viewModel: SkillsViewModel = hiltViewModel()) {
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    var selectedSkill by remember { mutableStateOf<SkillEntity?>(null) }

    selectedSkill?.let { skill ->
        AlertDialog(
            onDismissRequest = { selectedSkill = null },
            title = { Text(skill.name) },
            text = {
                Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                    Text(skill.description, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Text(skill.instructions, style = MaterialTheme.typography.bodySmall)
                    if (skill.status == "DRAFT" || skill.status == "LEARN") {
                        Spacer(Modifier.height(12.dp))
                        val reviewMessage = if (skill.status == "LEARN") {
                            "This revision draft came from a run that did not pass verification. It stays inactive until you approve it, and has not been proven to work."
                        } else {
                            "This procedure stays inactive until you approve it. Review its source and every step first."
                        }
                        Text(reviewMessage, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                if (skill.status == "DRAFT" || skill.status == "LEARN") {
                    Button(onClick = { viewModel.approveDraft(skill.id); selectedSkill = null }) { Text("Approve and activate") }
                } else TextButton(onClick = { selectedSkill = null }) { Text("Close") }
            },
            dismissButton = { if (skill.status == "DRAFT" || skill.status == "LEARN") TextButton(onClick = { selectedSkill = null }) { Text("Keep as draft") } },
        )
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = {
                Column {
                    Text("Learned skills", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Procedures T1000 distilled from verified successes",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextFaint,
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )

        if (skills.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No skills yet. When T1000 completes and verifies a task, it distills a reusable procedure and it appears here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextFaint,
                    modifier = Modifier.padding(32.dp),
                )
            }
        } else {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(skills, key = { it.id }) { skill -> SkillCard(skill) { selectedSkill = skill } }
            }
        }
    }
}

@Composable
private fun SkillCard(skill: SkillEntity, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(skill.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusChip(skill.status)
        }
        Spacer(Modifier.height(6.dp))
        Text(skill.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Metric("v${skill.version}")
            if (skill.timesUsed == 0) {
                Metric("no run history")
            } else {
                Metric("${(skill.successRate * 100).toInt()}% success")
                Metric("used ${skill.timesUsed}×")
            }
        }
    }
}

@Composable
private fun StatusChip(statusString: String) {
    val status = runCatching { SkillStatus.valueOf(statusString) }.getOrDefault(SkillStatus.DRAFT)
    val (label, color) = when (status) {
        SkillStatus.VERIFIED, SkillStatus.STORE, SkillStatus.USE -> "VERIFIED" to MintAccent
        SkillStatus.DEPRECATED -> "DEPRECATED" to RoseError
        else -> "DRAFT" to AmberWarn
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun Metric(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
        color = TextFaint,
        modifier = Modifier.padding(end = 16.dp),
    )
}
