package com.aura.ai.ui.dj

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.navigation.compose.hiltViewModel
import com.aura.ai.dj.domain.DjMode
import com.aura.ai.dj.remote.VirtualDjAction

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DjScreen(viewModel: DjViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val playback = state.playback
    val modes = listOf(
        DjMode.CURRENT_VIBE, DjMode.ENERGY_UP, DjMode.ENERGY_DOWN,
        DjMode.WEDDING_BACKGROUND, DjMode.CORPORATE, DjMode.PARTY_OPEN_FORMAT,
    )

    Scaffold(topBar = { TopAppBar(title = { Text("DJ Auto-Pilot") }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Control VirtualDJ 8 on your PC", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Install and enable VirtualDJ's Network Control extension on the PC (VirtualDJ 2023 or newer with a Pro license). Put the phone and PC on the same Wi-Fi, allow the plugin through Windows Firewall, and enter the PC's private Wi-Fi IPv4 address. Select tracks in VirtualDJ's PC browser, then queue that selection here or by voice.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = state.virtualDjHost,
                                onValueChange = viewModel::changeVirtualDjHost,
                                modifier = Modifier.weight(2f),
                                label = { Text("PC local IP") },
                                placeholder = { Text("192.168.1.20") },
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = state.virtualDjPort,
                                onValueChange = viewModel::changeVirtualDjPort,
                                modifier = Modifier.weight(1f),
                                label = { Text("Port") },
                                singleLine = true,
                            )
                        }
                        OutlinedTextField(
                            value = state.virtualDjPassword,
                            onValueChange = viewModel::changeVirtualDjPassword,
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Optional plugin password") },
                            placeholder = { Text(if (state.virtualDjPasswordSaved) "Leave blank to keep the saved password" else "Only if set in VirtualDJ") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = viewModel::testVirtualDjConnection, enabled = !state.virtualDjBusy) {
                                Text(if (state.virtualDjBusy) "Connecting…" else "Save and test")
                            }
                            if (state.virtualDjPasswordSaved) {
                                OutlinedButton(onClick = viewModel::clearVirtualDjPassword, enabled = !state.virtualDjBusy) {
                                    Text("Clear password")
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { viewModel.controlVirtualDj(VirtualDjAction.START_AUTOMIX) }, enabled = !state.virtualDjBusy, modifier = Modifier.weight(1f)) { Text("Start") }
                            OutlinedButton(onClick = { viewModel.controlVirtualDj(VirtualDjAction.PAUSE) }, enabled = !state.virtualDjBusy, modifier = Modifier.weight(1f)) { Text("Pause") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { viewModel.controlVirtualDj(VirtualDjAction.RESUME) }, enabled = !state.virtualDjBusy, modifier = Modifier.weight(1f)) { Text("Resume") }
                            OutlinedButton(onClick = { viewModel.controlVirtualDj(VirtualDjAction.SKIP_TRACK) }, enabled = !state.virtualDjBusy, modifier = Modifier.weight(1f)) { Text("Skip track") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { viewModel.controlVirtualDj(VirtualDjAction.MIX_NOW) }, enabled = !state.virtualDjBusy, modifier = Modifier.weight(1f)) { Text("Mix now") }
                            OutlinedButton(onClick = { viewModel.controlVirtualDj(VirtualDjAction.STOP_AUTOMIX) }, enabled = !state.virtualDjBusy, modifier = Modifier.weight(1f)) { Text("Stop Automix") }
                        }
                        OutlinedButton(
                            onClick = { viewModel.controlVirtualDj(VirtualDjAction.QUEUE_SELECTED_TRACKS) },
                            enabled = !state.virtualDjBusy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Queue selected VirtualDJ tracks") }
                        state.virtualDjStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            item {
                Text("Choose a set style. Aura plays tracks from your connected Music Library and selects the next track using genre and estimated energy.", style = MaterialTheme.typography.bodyMedium)
                Text("This first version plays one track at a time. It does not beat-match or crossfade, and BPM/key are not read from your files.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            itemsIndexed(modes.chunked(2)) { _, rowModes ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    rowModes.forEach { mode ->
                        val selected = state.mode == mode
                        if (selected) Button(onClick = { viewModel.setMode(mode) }, modifier = Modifier.weight(1f)) {
                            Text(mode.displayName())
                        } else OutlinedButton(onClick = { viewModel.setMode(mode) }, modifier = Modifier.weight(1f)) {
                            Text(mode.displayName())
                        }
                    }
                }
            }
            item {
                Button(onClick = viewModel::startSet, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                    if (state.busy) CircularProgressIndicator() else Text("Start ${state.mode.displayName()} set")
                }
            }
            state.message?.let { message -> item { Text(message, style = MaterialTheme.typography.bodyMedium) } }
            playback.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
            playback.currentTrack?.let { track ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Now playing", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(track.title, style = MaterialTheme.typography.titleLarge)
                            Text(listOf(track.artist, track.genre.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                            if (playback.isPreparing) Text("Loading audio…", style = MaterialTheme.typography.bodySmall)
                            LinearProgressIndicator(
                                progress = { if (playback.durationMs > 0) (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f) else 0f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("${formatTime(playback.positionMs)} / ${formatTime(playback.durationMs)}", style = MaterialTheme.typography.labelSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(onClick = viewModel::previous, modifier = Modifier.weight(1f)) { Text("Previous") }
                                Button(onClick = viewModel::togglePlayback, enabled = !playback.isPreparing, modifier = Modifier.weight(1f)) {
                                    Text(if (playback.isPlaying) "Pause" else "Resume")
                                }
                                OutlinedButton(onClick = viewModel::next, modifier = Modifier.weight(1f)) { Text("Next") }
                            }
                            OutlinedButton(onClick = viewModel::stop, modifier = Modifier.fillMaxWidth()) { Text("Take control · Stop set") }
                            Text("Track ${playback.index + 1} of ${playback.queue.size}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                itemsIndexed(playback.queue.drop(playback.index + 1)) { _, next ->
                    Text("Up next · ${next.title}${if (next.artist.isBlank()) "" else " · ${next.artist}"}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0) / 1000)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
