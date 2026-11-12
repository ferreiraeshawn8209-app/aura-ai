package com.aura.ai.ui.creations

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.ai.media.GeneratedMediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreationsScreen(viewModel: CreationsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(title = { Text("Creations") }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create an image or short video", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Uses the OpenRouter API key from Settings. Image generation uses a fast image model; video generation makes a short 720p clip and may take several minutes. Provider charges may apply.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = state.prompt,
                            onValueChange = viewModel::setPrompt,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 7,
                            label = { Text("Describe what to create") },
                            placeholder = { Text("A bright, hand-drawn logo for a local bakery…") },
                            shape = RoundedCornerShape(12.dp),
                        )
                        OutlinedTextField(
                            value = state.firstFrameImageUrl,
                            onValueChange = viewModel::setFirstFrameImageUrl,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Starting image link (optional)") },
                            placeholder = { Text("https://example.com/image.jpg") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Text(
                            "For image-to-video, use a public HTTPS link that opens the image directly. OpenRouter will send it to the video provider. A photo stored only on this phone can’t be fetched by the provider.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = viewModel::createImage, enabled = state.busyKind == null) { Text("Create image") }
                            OutlinedButton(onClick = viewModel::createVideo, enabled = state.busyKind == null) {
                                Text(if (state.firstFrameImageUrl.isBlank()) "Create 4s video" else "Animate image · 4s")
                            }
                        }
                        state.busyKind?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(if (it == "video") "Creating video…" else "Creating image…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            if (state.assets.isNotEmpty()) {
                item { Text("Your media", style = MaterialTheme.typography.titleMedium) }
                items(state.assets, key = { it.fileName }) { asset -> MediaCard(asset) }
            }
        }
    }
}

@Composable
private fun MediaCard(asset: GeneratedMediaAsset) {
    val context = LocalContext.current
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (asset.kind == "video") "Video" else "Image", style = MaterialTheme.typography.titleSmall)
            if (asset.kind == "video") VideoPreview(asset.path) else ImagePreview(asset.path)
            Text(asset.prompt, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(asset.createdAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { shareAsset(context, asset) }) { Text("Share") }
        }
    }
}

private fun shareAsset(context: Context, asset: GeneratedMediaAsset) {
    runCatching {
        val file = File(asset.path).canonicalFile
        val allowedDirectory = File(context.filesDir, "generated_media").canonicalFile
        require(file.isFile && file.parentFile == allowedDirectory)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mimeType = if (asset.kind == "video") "video/mp4" else when (file.extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = android.content.ClipData.newUri(context.contentResolver, asset.fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Share creation"))
    }.onFailure {
        Toast.makeText(context, "Couldn’t prepare this creation to share.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun ImagePreview(path: String) {
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val sample = max(1, max(bounds.outWidth / 1200, bounds.outHeight / 900))
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
    bitmap?.let {
        Image(bitmap = it.asImageBitmap(), contentDescription = "Generated image", modifier = Modifier.fillMaxWidth().height(260.dp))
    } ?: Spacer(Modifier.fillMaxWidth().height(80.dp))
}

@Composable
private fun VideoPreview(path: String) {
    val player = remember(path) { mutableStateOf<VideoView?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(220.dp),
            factory = { viewContext ->
                VideoView(viewContext).apply {
                    setVideoURI(Uri.fromFile(File(path)))
                    setOnPreparedListener { it.isLooping = false }
                    player.value = this
                }
            },
            onRelease = { view -> view.stopPlayback(); if (player.value === view) player.value = null },
        )
        OutlinedButton(
            onClick = { player.value?.let { if (it.isPlaying) it.pause() else it.start() } },
            enabled = player.value != null,
        ) { Text("Play / pause") }
    }
}
