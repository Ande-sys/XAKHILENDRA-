package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SimulatorEngine
import com.example.model.Candle
import com.example.model.ChartDrawing
import com.example.model.ChartType
import com.example.model.DrawingTool
import com.example.model.OrderSide
import com.example.model.StockItem
import com.example.model.Timeframe
import com.example.ui.components.TradingChartCanvas
import com.example.ui.theme.BrandPurple
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.ChartConfig
import com.example.viewmodel.TradingUiState
import java.util.Locale
import kotlin.random.Random

@Composable
fun StockDetailScreen(
    stock: StockItem,
    state: TradingUiState,
    onBack: () -> Unit,
    onTimeframeChange: (Timeframe) -> Unit,
    onUpdateConfig: ((ChartConfig) -> ChartConfig) -> Unit,
    onAddDrawing: (ChartDrawing) -> Unit,
    onClearDrawings: (String) -> Unit,
    onSetAlert: (String, Double) -> Unit,
    onOpenOrderSheet: (OrderSide) -> Unit,
    onOpenStockChat: (String) -> Unit,
    onAskAi: () -> Unit
) {
    BackHandler(onBack = onBack)

    val tc = LocalTradingColors.current
    var inspectedCandle by remember(stock.symbol, state.chartConfig.timeframe) { mutableStateOf<Candle?>(null) }
    var showAlertDialog by remember { mutableStateOf(false) }
    var alertPriceInput by remember(stock.symbol) {
        mutableStateOf(String.format(Locale.US, "%.2f", stock.price * 1.01))
    }

    val activeCandle = inspectedCandle ?: state.activeCandles.lastOrNull()
    val deltaColor = if (stock.isUp) tc.up else tc.down
    val activeAlertsCount = state.alerts.count { it.symbol == stock.symbol }

    val depthRows = remember(stock.symbol, (stock.price * 10).toInt()) {
        val rng = Random(stock.symbol.hashCode() + (stock.price * 10).toInt())
        (1..5).map { level ->
            Triple(
                rng.nextInt(60, 960),
                stock.price - level * 0.05,
                Pair(stock.price + level * 0.05, rng.nextInt(60, 960))
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tc.card)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("stock_detail_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to watchlist")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(stock.symbol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("NSE · ${stock.name}", style = MaterialTheme.typography.labelSmall, color = tc.muted, maxLines = 1)
            }
            IconButton(onClick = { onOpenStockChat(stock.symbol) }) {
                Icon(
                    Icons.AutoMirrored.Filled.Chat,
                    contentDescription = "Open #${stock.symbol} chat room",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onAskAi) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = "Ask AI about ${stock.symbol}",
                    tint = BrandPurple
                )
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 8.dp)) {
                Text(
                    text = SimulatorEngine.formatInr(stock.price),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = deltaColor
                )
                Text(
                    text = String.format(Locale.US, "%+.2f (%+.2f%%)", stock.change, stock.changePct),
                    style = MaterialTheme.typography.labelSmall,
                    color = deltaColor
                )
            }
        }
        HorizontalDivider(color = tc.line)

        // Scrollable Chart & Details body
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Timeframe & Zoom row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(Timeframe.entries) { tf ->
                    FilterChip(
                        selected = state.chartConfig.timeframe == tf,
                        onClick = { onTimeframeChange(tf) },
                        label = { Text(tf.label, fontSize = 12.sp) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { showAlertDialog = true },
                        leadingIcon = { Icon(Icons.Filled.NotificationsActive, null, modifier = Modifier.size(16.dp)) },
                        label = { Text(if (activeAlertsCount > 0) "Alert ($activeAlertsCount)" else "Alert", fontSize = 12.sp) }
                    )
                }
                item {
                    IconButton(onClick = { onUpdateConfig { it.copy(visibleCount = it.visibleCount + 12) } }) {
                        Icon(Icons.Filled.Remove, contentDescription = "Zoom out chart")
                    }
                }
                item {
                    IconButton(onClick = { onUpdateConfig { it.copy(visibleCount = it.visibleCount - 12) } }) {
                        Icon(Icons.Filled.Add, contentDescription = "Zoom in chart")
                    }
                }
            }

            // Chart Types & Technical Indicators row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                items(ChartType.entries) { ct ->
                    FilterChip(
                        selected = state.chartConfig.chartType == ct,
                        onClick = { onUpdateConfig { it.copy(chartType = ct) } },
                        label = { Text(ct.label, fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showMa20,
                        onClick = { onUpdateConfig { it.copy(showMa20 = !it.showMa20) } },
                        label = { Text("MA20", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showEma21,
                        onClick = { onUpdateConfig { it.copy(showEma21 = !it.showEma21) } },
                        label = { Text("EMA21", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showBollinger,
                        onClick = { onUpdateConfig { it.copy(showBollinger = !it.showBollinger) } },
                        label = { Text("BB", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showRsi,
                        onClick = { onUpdateConfig { it.copy(showRsi = !it.showRsi) } },
                        label = { Text("RSI", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showMacd,
                        onClick = { onUpdateConfig { it.copy(showMacd = !it.showMacd) } },
                        label = { Text("MACD", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showVwap,
                        onClick = { onUpdateConfig { it.copy(showVwap = !it.showVwap) } },
                        label = { Text("VWAP", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showSupertrend,
                        onClick = { onUpdateConfig { it.copy(showSupertrend = !it.showSupertrend) } },
                        label = { Text("Supertrend", fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = state.chartConfig.showVolumeProfile,
                        onClick = { onUpdateConfig { it.copy(showVolumeProfile = !it.showVolumeProfile) } },
                        label = { Text("Vol Profile", fontSize = 11.sp) }
                    )
                }
            }

            // Drawing Tools Row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                items(DrawingTool.entries) { tool ->
                    FilterChip(
                        selected = state.chartConfig.activeDrawingTool == tool,
                        onClick = { onUpdateConfig { it.copy(activeDrawingTool = tool) } },
                        label = { Text(tool.label, fontSize = 11.sp) }
                    )
                }
                if (state.drawings.any { it.symbol == stock.symbol }) {
                    item {
                        AssistChip(
                            onClick = { onClearDrawings(stock.symbol) },
                            leadingIcon = { Icon(Icons.Filled.DeleteSweep, null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Clear", fontSize = 11.sp) }
                        )
                    }
                }
            }

            // Main Chart Canvas
            Surface(
                color = tc.card,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                TradingChartCanvas(
                    symbol = stock.symbol,
                    candles = state.activeCandles,
                    prevClose = stock.prevClose,
                    config = state.chartConfig,
                    drawings = state.drawings,
                    onPanDelta = { delta ->
                        onUpdateConfig { cfg -> cfg.copy(panOffset = cfg.panOffset + delta) }
                    },
                    onSelectCandle = { inspectedCandle = it },
                    onAddDrawing = onAddDrawing
                )
            }

            // OHLC strip
            if (activeCandle != null) {
                val cCol = if (activeCandle.close >= activeCandle.open) tc.up else tc.down
                val cPct = ((activeCandle.close - activeCandle.open) / activeCandle.open.coerceAtLeast(0.01)) * 100.0
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%s %s  O %.2f  H %.2f  L %.2f  C %.2f (%+.2f%%)",
                            activeCandle.dateLabel,
                            if (activeCandle.timeLabel != activeCandle.dateLabel) activeCandle.timeLabel else "",
                            activeCandle.open,
                            activeCandle.high,
                            activeCandle.low,
                            activeCandle.close,
                            cPct
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = cCol
                    )
                    Text(
                        text = "Vol ${SimulatorEngine.formatVolume(activeCandle.volume)} · Source: ${stock.providerLabel} · Drag chart to pan, tap to inspect",
                        style = MaterialTheme.typography.labelSmall,
                        color = tc.muted
                    )
                }
            }

            // Technical Signal Card
            state.activeSignal?.let { sig ->
                Surface(
                    color = tc.card,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Technical signal (RSI, MA20, MACD)", style = MaterialTheme.typography.labelMedium, color = tc.muted)
                            Text("Paper trading · Not advice", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sig.label,
                            style = MaterialTheme.typography.headlineMedium,
                            color = when (sig.isBullish) {
                                true -> tc.up
                                false -> tc.down
                                null -> MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = String.format(
                                Locale.US,
                                "RSI %.1f · MA20 %s · VWAP %s · Supertrend %s",
                                sig.rsi14,
                                SimulatorEngine.formatInr(sig.ma20),
                                SimulatorEngine.formatInr(sig.vwap),
                                if (sig.supertrendUp) "Bullish" else "Bearish"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = tc.muted
                        )
                    }
                }
            }

            // Key Price Stats
            val daySlice = state.activeCandles.takeLast(75)
            val openVal = daySlice.firstOrNull()?.open ?: stock.prevClose
            val dayHi = daySlice.maxOfOrNull { it.high } ?: stock.price
            val dayLo = daySlice.minOfOrNull { it.low } ?: stock.price
            val stats = listOf(
                "Open" to openVal,
                "Prev close" to stock.prevClose,
                "Day high" to dayHi,
                "Day low" to dayLo,
                "52W high" to stock.price * 1.31,
                "52W low" to stock.price * 0.69
            )
            Surface(
                color = tc.card,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    stats.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            pair.forEach { (label, value) ->
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = tc.muted)
                                    Text(
                                        SimulatorEngine.formatInr(value),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Market Depth (Demo)
            Surface(
                color = tc.card,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Market depth", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Surface(color = tc.bg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "Demo",
                                style = MaterialTheme.typography.labelSmall,
                                color = tc.muted,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bid Qty · Price", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                        Text("Offer Price · Qty", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    depthRows.forEach { (bidQty, bidPx, offerPair) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = String.format(Locale.US, "%d · %.2f", bidQty, bidPx),
                                style = MaterialTheme.typography.bodySmall,
                                color = tc.up
                            )
                            Text(
                                text = String.format(Locale.US, "%.2f · %d", offerPair.first, offerPair.second),
                                style = MaterialTheme.typography.bodySmall,
                                color = tc.down
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Sticky Sell / Buy footer
        HorizontalDivider(color = tc.line)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tc.card)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = { onOpenOrderSheet(OrderSide.SELL) },
                colors = ButtonDefaults.buttonColors(containerColor = tc.down, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("detail_sell_button")
            ) {
                Text("Sell", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Button(
                onClick = { onOpenOrderSheet(OrderSide.BUY) },
                colors = ButtonDefaults.buttonColors(containerColor = tc.up, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("detail_buy_button")
            ) {
                Text("Buy", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }

    if (showAlertDialog) {
        AlertDialog(
            onDismissRequest = { showAlertDialog = false },
            title = { Text("Price Alert · ${stock.symbol}") },
            text = {
                Column {
                    Text(
                        "Current price: ${SimulatorEngine.formatInr(stock.price)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tc.muted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = alertPriceInput,
                        onValueChange = { alertPriceInput = it },
                        label = { Text("Alert price (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    alertPriceInput.toDoubleOrNull()?.let { onSetAlert(stock.symbol, it) }
                    showAlertDialog = false
                }) { Text("Set Alert") }
            },
            dismissButton = {
                TextButton(onClick = { showAlertDialog = false }) { Text("Cancel") }
            }
        )
    }
}
