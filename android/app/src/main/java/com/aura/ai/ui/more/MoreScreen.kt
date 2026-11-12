package com.aura.ai.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(onBrowser: () -> Unit, onSkills: () -> Unit, onMemory: () -> Unit, onSettings: () -> Unit, onCreations: () -> Unit, onMusicLibrary: () -> Unit, onAssistantAccess: () -> Unit, onDj: () -> Unit, onResearch: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(title = { Text("More") }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("Your tools and preferences", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                Button(onClick = onAssistantAccess, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Assistant access", style = MaterialTheme.typography.titleMedium)
                        Text("Choose whether Aura can place calls and send SMS", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onMusicLibrary, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Music Library", style = MaterialTheme.typography.titleMedium)
                        Text("Sort songs by genre and find duplicate files", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onDj, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("DJ Auto-Pilot", style = MaterialTheme.typography.titleMedium)
                        Text("Play and sequence a set from your music folder", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onCreations, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Creations", style = MaterialTheme.typography.titleMedium)
                        Text("Generate images and short videos", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onBrowser, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Browser", style = MaterialTheme.typography.titleMedium)
                        Text("Search the web and open websites", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onSkills, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Skills", style = MaterialTheme.typography.titleMedium)
                        Text("Browse and manage agent skills", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onResearch, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Research", style = MaterialTheme.typography.titleMedium)
                        Text("Save sourced research and revisit topics daily", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onMemory, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Memory", style = MaterialTheme.typography.titleMedium)
                        Text("Review what Aura has remembered", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Button(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text("Settings", style = MaterialTheme.typography.titleMedium)
                        Text("AI provider, voice and app preferences", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
