package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ChargesCalculator
import com.example.domain.SimulatorEngine
import com.example.model.DataSourceMode
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.TradeOrder
import com.example.ui.theme.BrandPurple
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.TradingUiState
import java.util.Locale

@Composable
fun ToolsFundsJournalScreen(
    state: TradingUiState,
    userName: String,
    userEmail: String,
    onAddFunds: () -> Unit,
    onWithdrawFunds: () -> Unit,
    onUpdateOrderJournal: (String, String, String, String) -> Unit,
    onClearJournal: () -> Unit,
    onDataSourceChange: (DataSourceMode) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleMarketHours: (Boolean) -> Unit,
    onExportAccountJson: () -> String,
    onImportAccountJson: (String) -> Boolean,
    onSignOut: () -> Unit
) {
    val tc = LocalTradingColors.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = Journal, 1 = Pro Tools, 2 = Funds & Settings
    val tabs = listOf("Journal", "Pro Tools", "Funds & Settings")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tc.card)
                .padding(3.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                val selected = subTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) BrandPurple else Color.Transparent)
                        .clickable { subTab = idx }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else tc.muted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        when (subTab) {
            0 -> JournalSection(
                state = state,
                onUpdateOrderJournal = onUpdateOrderJournal,
                onClearJournal = onClearJournal
            )
            1 -> ProToolsSection(state = state)
            else -> FundsAndSettingsSection(
                state = state,
                userName = userName,
                userEmail = userEmail,
                onAddFunds = onAddFunds,
                onWithdrawFunds = onWithdrawFunds,
                onDataSourceChange = onDataSourceChange,
                onToggleTheme = onToggleTheme,
                onToggleMarketHours = onToggleMarketHours,
                onExportAccountJson = onExportAccountJson,
                onImportAccountJson = onImportAccountJson,
                onSignOut = onSignOut
            )
        }
    }
}

@Composable
private fun JournalSection(
    state: TradingUiState,
    onUpdateOrderJournal: (String, String, String, String) -> Unit,
    onClearJournal: () -> Unit
) {
    val tc = LocalTradingColors.current
    val context = LocalContext.current
    val executed = state.orders.filter { it.status == OrderStatus.EXECUTED }
    val buys = executed.count { it.side == OrderSide.BUY }
    val sells = executed.count { it.side == OrderSide.SELL }
    var editingOrder by remember { mutableStateOf<TradeOrder?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item {
            Surface(
                color = tc.card,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("TRADING JOURNAL · SIMULATOR", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                    Text("${executed.size}", style = MaterialTheme.typography.displaySmall)
                    Text("Recorded practice trades", style = MaterialTheme.typography.bodySmall, color = tc.muted)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val csv = ChargesCalculator.exportJournalCsv(state.orders)
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "XAKHILENDRA Pro Trading Journal CSV")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Export Trading Journal CSV"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_csv_button")
                        ) { Text("Export CSV") }
                        OutlinedButton(
                            onClick = onClearJournal,
                            modifier = Modifier.weight(1f)
                        ) { Text("Reset Journal") }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(color = tc.card, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Buy Orders", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                        Text("$buys", style = MaterialTheme.typography.headlineSmall, color = tc.up)
                    }
                }
                Surface(color = tc.card, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Sell Orders", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                        Text("$sells", style = MaterialTheme.typography.headlineSmall, color = tc.down)
                    }
                }
            }
        }

        if (executed.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Your practice trades will appear here. Tap any entry to add reason & emotion notes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tc.muted
                    )
                }
            }
        } else {
            items(executed, key = { it.id }) { ord ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tc.card)
                        .clickable { editingOrder = ord }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${ord.side.label} ${ord.symbol}",
                            fontWeight = FontWeight.Bold,
                            color = if (ord.side == OrderSide.BUY) tc.up else tc.down
                        )
                        Text(
                            text = "${ord.timeLabel} · ${ord.orderType.label} · ${ord.productType.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tc.muted
                        )
                        val tags = listOf(ord.reasonTag, ord.emotionTag, ord.note).filter { it.isNotBlank() }
                        Text(
                            text = if (tags.isEmpty()) "Tap to add journal reason & emotion" else tags.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${ord.quantity} × ${SimulatorEngine.formatInr(ord.price)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        if (ord.realisedPnl != 0.0) {
                            Text(
                                SimulatorEngine.formatSignedInr(ord.realisedPnl),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ord.realisedPnl >= 0) tc.up else tc.down
                            )
                        }
                    }
                }
                HorizontalDivider(color = tc.line)
            }
        }
    }

    editingOrder?.let { ord ->
        var reason by remember(ord.id) { mutableStateOf(ord.reasonTag) }
        var emotion by remember(ord.id) { mutableStateOf(ord.emotionTag) }
        var note by remember(ord.id) { mutableStateOf(ord.note) }
        AlertDialog(
            onDismissRequest = { editingOrder = null },
            title = { Text("Journal · ${ord.symbol}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Entry reason tag") }, singleLine = true)
                    OutlinedTextField(value = emotion, onValueChange = { emotion = it }, label = { Text("Emotion (Calm, FOMO…)") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Lesson learned") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateOrderJournal(ord.id, reason.trim(), emotion.trim(), note.trim())
                    editingOrder = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingOrder = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProToolsSection(state: TradingUiState) {
    val tc = LocalTradingColors.current
    val defaultStock = state.stocks.first()
    var capText by remember(state.funds) { mutableStateOf(state.funds.toInt().coerceAtLeast(1000).toString()) }
    var riskPctText by remember { mutableStateOf("1.0") }
    var entryText by remember { mutableStateOf(String.format(Locale.US, "%.2f", defaultStock.price)) }
    var stopText by remember { mutableStateOf(String.format(Locale.US, "%.2f", defaultStock.price * 0.98)) }

    val (budget, qty) = ChargesCalculator.computePositionSize(
        capital = capText.toDoubleOrNull() ?: 0.0,
        riskPct = riskPctText.toDoubleOrNull() ?: 0.0,
        entryPrice = entryText.toDoubleOrNull() ?: 0.0,
        stopLossPrice = stopText.toDoubleOrNull() ?: 0.0
    )

    val checklistItems = remember {
        listOf(
            "Write down the technical reason for entry",
            "Define stop-loss before placing the order",
            "Keep per-trade risk within 1–2% of virtual capital",
            "Review trade emotion & outcome in Journal"
        )
    }
    val checkedStates = remember { mutableStateListOf(false, false, false, false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("PRO TRADING WORKSPACE", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                    Text("Plan the trade. Manage the risk.", style = MaterialTheme.typography.headlineSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Educational calculator only. Paper trading · Not investment advice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tc.muted
                    )
                }
            }
        }

        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Position Size Calculator", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = capText,
                            onValueChange = { capText = it },
                            label = { Text("Account (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = riskPctText,
                            onValueChange = { riskPctText = it },
                            label = { Text("Risk (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = entryText,
                            onValueChange = { entryText = it },
                            label = { Text("Entry (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = stopText,
                            onValueChange = { stopText = it },
                            label = { Text("Stop-Loss (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(color = tc.bg, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Risk Budget", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                                Text(SimulatorEngine.formatInr(budget), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Surface(color = tc.bg, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Suggested Qty", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                                Text("$qty shares", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Pre-Trade Practice Checklist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    checklistItems.forEachIndexed { i, label ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { checkedStates[i] = !checkedStates[i] }
                        ) {
                            Checkbox(checked = checkedStates[i], onCheckedChange = { checkedStates[i] = it })
                            Text(label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun FundsAndSettingsSection(
    state: TradingUiState,
    userName: String,
    userEmail: String,
    onAddFunds: () -> Unit,
    onWithdrawFunds: () -> Unit,
    onDataSourceChange: (DataSourceMode) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleMarketHours: (Boolean) -> Unit,
    onExportAccountJson: () -> String,
    onImportAccountJson: (String) -> Boolean,
    onSignOut: () -> Unit
) {
    val tc = LocalTradingColors.current
    val context = LocalContext.current
    var showImportDialog by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Virtual Funds Card
        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Available Virtual Margin", style = MaterialTheme.typography.labelMedium, color = tc.muted)
                    Text(SimulatorEngine.formatInr(state.funds), style = MaterialTheme.typography.displaySmall)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onAddFunds,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandPurple, contentColor = Color.White),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_funds_button")
                        ) { Text("Add ₹10,000") }
                        OutlinedButton(
                            onClick = onWithdrawFunds,
                            modifier = Modifier.weight(1f)
                        ) { Text("Withdraw ₹5k") }
                    }
                }
            }
        }

        // Real Market Data Source Toggle
        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Market Data Source", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        state.providerStatus.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = tc.muted
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(tc.bg)
                            .padding(3.dp)
                    ) {
                        DataSourceMode.entries.forEach { mode ->
                            val selected = state.providerStatus.mode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) BrandPurple else Color.Transparent)
                                    .clickable { onDataSourceChange(mode) }
                                    .padding(vertical = 9.dp)
                                    .testTag("data_source_${mode.name}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (mode == DataSourceMode.SIMULATED) "Simulated (default)" else "Live / Delayed",
                                    color = if (selected) Color.White else tc.muted,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                    Text(
                        "Uses Yahoo Finance (.NS delayed), plus Twelve Data / Finnhub if configured via AI Studio Secrets. Falls back silently to simulator if offline or rate-limited.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tc.muted
                    )
                }
            }
        }

        // Trading Preferences
        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Simulator Preferences", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enforce NSE Market Hours (IST)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (state.isMarketOpenIst) "NSE Open now (9:15–15:30 IST)" else "NSE Closed right now · Off lets you practice 24×7",
                                style = MaterialTheme.typography.labelSmall,
                                color = tc.muted
                            )
                        }
                        Switch(checked = state.enforceMarketHours, onCheckedChange = onToggleMarketHours)
                    }
                    HorizontalDivider(color = tc.line)
                    OutlinedButton(onClick = onToggleTheme, modifier = Modifier.fillMaxWidth()) {
                        Text("Switch Light / Dark Theme (${state.themePreference.name})")
                    }
                }
            }
        }

        // Cloud Sync & JSON Backup
        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Account & Cloud Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("$userName · $userEmail", style = MaterialTheme.typography.bodySmall, color = tc.muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                val json = onExportAccountJson()
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_SUBJECT, "XAKHILENDRA Pro Account Backup JSON")
                                    putExtra(Intent.EXTRA_TEXT, json)
                                }
                                context.startActivity(Intent.createChooser(intent, "Export Account JSON"))
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Export JSON") }
                        OutlinedButton(
                            onClick = { importInput = ""; importError = null; showImportDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text("Import JSON") }
                    }
                    Button(
                        onClick = onSignOut,
                        colors = ButtonDefaults.buttonColors(containerColor = tc.down, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_out_button")
                    ) { Text("Sign Out") }
                }
            }
        }

        item {
            Text(
                text = "Educational simulator. Not SEBI-registered investment advice. No real money involved.",
                style = MaterialTheme.typography.labelSmall,
                color = tc.muted,
                modifier = Modifier.padding(bottom = 72.dp)
            )
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Account JSON") },
            text = {
                Column {
                    OutlinedTextField(
                        value = importInput,
                        onValueChange = { importInput = it; importError = null },
                        label = { Text("Paste exported JSON backup") },
                        maxLines = 6
                    )
                    importError?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(it, color = tc.down, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (onImportAccountJson(importInput)) {
                        showImportDialog = false
                    } else {
                        importError = "Invalid JSON backup format."
                    }
                }) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }
}
