package com.aura.ai.ui.builder

import android.graphics.Bitmap
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBuilderScreen(viewModel: AppBuilderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null) viewModel.export(uri)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(title = { Text("App builder") }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Describe a web app", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Aura creates a standalone HTML app, previews it without network access, and lets you export the file. This builder makes web apps, not installable Android APKs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("AI connection", style = MaterialTheme.typography.titleSmall)
                        val backend = state.backendStatus
                        Text(
                            when {
                                state.checkingBackend -> "Checking the selected model…"
                                backend == null -> "Backend status unavailable"
                                backend.ready -> "${backend.provider} connected · ${if (backend.isLocal) "local" else "cloud"} inference"
                                else -> "${backend.provider} disconnected or not ready"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (backend?.ready == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        backend?.let {
                            Text("Model: ${it.model}", style = MaterialTheme.typography.bodySmall)
                            it.endpoint?.let { endpoint -> Text("Endpoint: $endpoint", style = MaterialTheme.typography.bodySmall) }
                            Text(it.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = viewModel::refreshBackendStatus, enabled = !state.checkingBackend) {
                            Text("Refresh connection")
                        }
                        OutlinedTextField(
                            value = state.prompt,
                            onValueChange = viewModel::setPrompt,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 7,
                            label = { Text("What should the app do?") },
                            placeholder = { Text("A simple stock and expense tracker for my small business…") },
                            shape = RoundedCornerShape(12.dp),
                        )
                        Button(onClick = viewModel::generate, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                            Text(if (state.busy) "Building…" else "Build app")
                        }
                        if (state.busy) CircularProgressIndicator()
                        state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            state.app?.let { app ->
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(app.fileName, style = MaterialTheme.typography.titleSmall)
                            if (state.showingCode) {
                                SelectionContainer {
                                    Text(app.html, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                                }
                            } else {
                                AndroidView(
                                    modifier = Modifier.fillMaxWidth().height(420.dp),
                                    factory = {
                                        WebView(context).apply {
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.allowFileAccess = false
                                            settings.allowContentAccess = false
                                            settings.blockNetworkLoads = true
                                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
                                                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) { handler.cancel() }
                                            }
                                        }
                                    },
                                    update = { webView ->
                                        if (webView.tag != app.fileName) {
                                            webView.tag = app.fileName
                                            webView.loadDataWithBaseURL("https://aura.local/", app.html, "text/html", "UTF-8", null)
                                        }
                                    },
                                )
                            }
                            OutlinedButton(onClick = viewModel::toggleCode, modifier = Modifier.fillMaxWidth()) {
                                Text(if (state.showingCode) "Show preview" else "View generated code")
                            }
                            Button(onClick = { exportPicker.launch(app.fileName) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Export HTML")
                            }
                        }
                    }
                }
            }
        }
    }
}
