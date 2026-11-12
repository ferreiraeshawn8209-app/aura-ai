package com.aura.ai.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(viewModel: BrowserViewModel = hiltViewModel<BrowserViewModel>()) {
    val browserState by viewModel.state.collectAsState()
    var address by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(browserState.currentUrl) {
        if (browserState.currentUrl.isNotBlank()) address = browserState.currentUrl
    }

    BackHandler(enabled = browserState.canGoBack) { viewModel.goBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(browserState.title, maxLines = 1) },
                actions = {
                    IconButton(onClick = viewModel::goBack, enabled = browserState.canGoBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    IconButton(onClick = viewModel::goForward, enabled = browserState.canGoForward) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Forward")
                    }
                    IconButton(onClick = viewModel::reload) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reload")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Search or enter HTTPS address") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { viewModel.navigate(address) }),
                )
                IconButton(onClick = { viewModel.navigate(address) }) { Text("Go") }
            }
            browserState.lastError?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (browserState.progress in 1..99) {
                LinearProgressIndicator(
                    progress = browserState.progress / 100f,
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewModel.browserView() },
            )
        }
    }
}
