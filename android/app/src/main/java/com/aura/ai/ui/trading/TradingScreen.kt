package com.aura.ai.ui.trading

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.ai.ui.theme.MintAccent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TradingScreen(viewModel: TradingViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text("Trading demo") },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("DEMO MODE · NO LIVE ORDERS", color = MintAccent, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This connects only to Binance Spot Demo Mode. Orders use simulated funds; live Binance trading is not enabled here. Demo performance does not predict live results.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Open demo positions · USDT pairs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::watchPositions, enabled = !state.positionsLoading) {
                                Text(if (state.positionsLoading) "Refreshing…" else "Refresh")
                            }
                        }
                        Text(
                            "Read-only average-cost estimates from Binance demo fills. Only active USDT spot pairs with a complete recent trade history are listed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.positionsMessage?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        state.positions.forEach { position ->
                            Spacer(Modifier.height(10.dp))
                            Text(position.symbol, style = MaterialTheme.typography.bodyLarge)
                            Text("${"%.8f".format(position.quantity)} · entry ${"%.8f".format(position.entryPrice)} USDT · now ${"%.8f".format(position.currentPrice)} USDT", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "Unrealized P/L: ${"%.8f".format(position.pnl)} USDT (${"%.2f".format(position.pnlPercent)}%)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (position.pnl >= 0.0) MintAccent else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Market", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = state.symbol,
                                onValueChange = viewModel::setSymbol,
                                label = { Text("Symbol") },
                                placeholder = { Text("BTCUSDT") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            OutlinedButton(onClick = viewModel::watchMarket, modifier = Modifier.padding(top = 8.dp)) {
                                Text("Refresh price")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            state.price?.let { "${state.symbol}  $" + "%.8f".format(it) } ?: "Waiting for market price…",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        state.changePercent?.let { Text("24h change: %.2f%%".format(it), color = if (it >= 0) MintAccent else MaterialTheme.colorScheme.error) }
                        if (state.high != null && state.low != null) {
                            Text("24h high $" + "%.8f".format(state.high) + " · low $" + "%.8f".format(state.low), style = MaterialTheme.typography.bodySmall)
                        }
                        if (state.loading && state.price == null) {
                            Spacer(Modifier.height(8.dp))
                            CircularProgressIndicator()
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Place a demo market order", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("BUY", "SELL").forEach { side ->
                                if (state.side == side) Button(onClick = { viewModel.setSide(side) }) { Text(side) }
                                else OutlinedButton(onClick = { viewModel.setSide(side) }) { Text(side) }
                            }
                        }
                        OutlinedTextField(
                            value = state.quantity,
                            onValueChange = viewModel::setQuantity,
                            label = { Text("Quantity (${state.symbol})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = viewModel::placeDemoOrder, enabled = !state.loading && state.credentialsSaved) {
                            Text(if (state.credentialsSaved) "Place demo ${state.side.lowercase()}" else "Add demo API key below first")
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Position · ${state.symbol}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::loadPosition, enabled = !state.positionLoading) {
                                Text(if (state.positionLoading) "Loading…" else "Refresh")
                            }
                        }
                        Text(
                            "Average-cost position from this symbol's demo trade history; live P/L updates with the market stream. P/L is in the pair's quote asset.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        state.positionMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        state.position?.let { position ->
                            Spacer(Modifier.height(8.dp))
                            Text("${"%.8f".format(position.quantity)} ${state.symbol}", style = MaterialTheme.typography.bodyLarge)
                            Text("Average entry: ${"%.8f".format(position.entryPrice)}", style = MaterialTheme.typography.bodyMedium)
                            Text("Current: ${"%.8f".format(position.currentPrice)}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Unrealized P/L: ${"%.8f".format(position.pnl)} (${"%.2f".format(position.pnlPercent)}%)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (position.pnl >= 0.0) MintAccent else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Demo account balances", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::loadBalances, enabled = !state.balancesLoading) {
                                Text(if (state.balancesLoading) "Loading…" else "Refresh")
                            }
                        }
                        Text(
                            "Simulated Binance Spot balances; free and locked amounts are shown in each asset's units.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        state.balancesMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        state.balances.forEach { balance ->
                            Spacer(Modifier.height(8.dp))
                            Text("${balance.asset} · ${"%.8f".format(balance.total)} total", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${"%.8f".format(balance.free)} free · ${"%.8f".format(balance.locked)} locked",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Recent demo orders", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = viewModel::loadOrderHistory, enabled = !state.historyLoading) {
                                Text(if (state.historyLoading) "Loading…" else "Refresh")
                            }
                        }
                        Text("History for ${state.symbol.trim().ifBlank { "the selected symbol" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Open or partially filled demo orders can be cancelled here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val historyStatus = state.historyMessage
                            ?: if (state.credentialsSaved) "Refresh to load recent orders." else "Save Binance Demo credentials below to view order history."
                        Text(historyStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.orderHistory.forEach { order ->
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${order.side} ${order.quantity} ${order.symbol} · ${order.status}",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        "${order.type}${order.price?.let { " @ ${"%.8f".format(it)}" }.orEmpty()} · ${SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(order.timestamp))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (com.aura.ai.trading.data.repository.BinanceDemoOrderPolicy.isCancellable(order.status)) {
                                    OutlinedButton(
                                        onClick = { viewModel.cancelDemoOrder(order) },
                                        enabled = state.cancellingOrderId == null,
                                    ) {
                                        Text(if (state.cancellingOrderId == order.id) "Cancelling…" else "Cancel")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Connect Binance Demo Mode", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "In Binance, open Demo Trading and create a demo API key. Paste that demo key here. Do not use a live API key. Aura checks the credentials against the demo account before saving them encrypted on this phone. It does not request withdrawal access.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = state.apiKey,
                            onValueChange = viewModel::setApiKey,
                            label = { Text("Demo API key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = state.apiSecret,
                            onValueChange = viewModel::setApiSecret,
                            label = { Text("Demo API secret") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = viewModel::saveCredentials, enabled = !state.savingCredentials) {
                            Text(if (state.savingCredentials) "Checking…" else "Test and save demo credentials")
                        }
                        if (state.credentialsSaved) {
                            Spacer(Modifier.height(6.dp))
                            Text("Demo credentials saved on this phone", color = MintAccent, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            state.message?.let { message ->
                item { Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
