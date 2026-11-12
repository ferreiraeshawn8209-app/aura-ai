package com.aura.ai.ui.music

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLibraryScreen(viewModel: MusicLibraryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(viewModel::selectFolder) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove duplicate files?") },
            text = { Text("Aura compares full file contents and plans to keep the first listed copy in each matching group. It rechecks both files before deleting an extra copy. Deletion cannot be undone here.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.removeDuplicates() }) { Text("Remove duplicates") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Music Library") }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Choose a folder containing your music. Sorting uses each file's embedded genre. Duplicate scans compare full file contents and can take longer for large libraries.", style = MaterialTheme.typography.bodyMedium)
            }
            item {
                Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.folder.isBlank()) "Choose music folder" else "Change music folder")
                }
            }
            if (state.folder.isNotBlank()) {
                item { Text("A music folder is connected.", color = MaterialTheme.colorScheme.primary) }
                item {
                    Button(onClick = viewModel::scan, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Scan for duplicates") }
                }
                item {
                    Button(onClick = viewModel::organize, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Sort songs into genre folders") }
                }
            }
            state.message?.let { message -> item { Text(message, style = MaterialTheme.typography.bodyMedium) } }
            if (state.busy) item { CircularProgressIndicator() }
            state.scan?.let { scan ->
                item { Text("${scan.files.size} audio files · ${scan.duplicateGroups.size} duplicate groups", style = MaterialTheme.typography.titleMedium) }
                if (scan.files.any { it.genre.isBlank() }) {
                    item { Text("Files without embedded genre information will go into ‘Unknown genre’.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(scan.duplicateGroups) { group ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${group.size} identical copies", style = MaterialTheme.typography.titleSmall)
                            group.forEachIndexed { index, file ->
                                val disposition = if (index == 0) "KEEP" else "REMOVE IF STILL IDENTICAL"
                                Text("$disposition · ${file.name}${if (file.artist.isNotBlank()) " · ${file.artist}" else ""}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (scan.duplicateCount > 0) {
                    item {
                        Button(onClick = { confirmDelete = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text("Review and remove ${scan.duplicateCount} extra copies")
                        }
                    }
                }
            }
        }
    }
}
