package com.example.ui.screens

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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SimulatorEngine
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.ProductType
import com.example.model.SharedTradeCard
import com.example.ui.components.EquityCurveCanvas
import com.example.ui.theme.AllocationPalette
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.TradingUiState
import java.util.Locale
import kotlin.math.abs

@Composable
fun PortfolioAndOrdersScreen(
    state: TradingUiState,
    onOpenStock: (String) -> Unit,
    onExitPosition: (String) -> Unit,
    onSquareOffAllIntraday: () -> Unit,
    onCancelOrder: (String) -> Unit,
    onShareTradeToChat: (SharedTradeCard) -> Unit
) {
    val tc = LocalTradingColors.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = Holdings, 1 = Orders, 2 = Analytics
    val subTabs = listOf("Holdings", "Orders (${state.orders.size})", "Analytics")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg)
    ) {
        // Segmented sub-tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tc.card)
                .padding(3.dp)
        ) {
            subTabs.forEachIndexed { idx, label ->
                val selected = subTab == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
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
            0 -> HoldingsContent(
                state = state,
                onOpenStock = onOpenStock,
                onExitPosition = onExitPosition,
                onSquareOffAllIntraday = onSquareOffAllIntraday,
                onShareTradeToChat = onShareTradeToChat
            )
            1 -> OrdersContent(
                state = state,
                onCancelOrder = onCancelOrder,
                onShareTradeToChat = onShareTradeToChat
            )
            else -> AnalyticsContent(state = state)
        }
    }
}

@Composable
private fun HoldingsContent(
    state: TradingUiState,
    onOpenStock: (String) -> Unit,
    onExitPosition: (String) -> Unit,
    onSquareOffAllIntraday: () -> Unit,
    onShareTradeToChat: (SharedTradeCard) -> Unit
) {
    val tc = LocalTradingColors.current
    val stockMap = state.stocks.associateBy { it.symbol }
    val holdings = state.positions.values.filter { it.quantity != 0 }

    var invested = 0.0
    var currentVal = 0.0
    holdings.forEach { pos ->
        val ltp = stockMap[pos.symbol]?.price ?: pos.avgPrice
        invested += abs(pos.quantity) * pos.avgPrice
        currentVal += if (pos.quantity > 0) pos.quantity * ltp
        else (2 * abs(pos.quantity) * pos.avgPrice) - (abs(pos.quantity) * ltp)
    }
    val totalPnl = currentVal - invested
    val hasIntraday = holdings.any { it.productType == ProductType.INTRADAY }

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
                    Text("Current value", style = MaterialTheme.typography.labelMedium, color = tc.muted)
                    Text(
                        text = SimulatorEngine.formatInr(currentVal),
                        style = MaterialTheme.typography.displaySmall
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${SimulatorEngine.formatSignedInr(totalPnl)} unrealised returns",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (totalPnl >= 0) tc.up else tc.down
                    )
                    Text(
                        text = "Invested ${SimulatorEngine.formatInr(invested)} · Available funds ${SimulatorEngine.formatInr(state.funds)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tc.muted
                    )
                    if (hasIntraday) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onSquareOffAllIntraday,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = tc.down),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Square Off All Intraday Positions (3:15 PM IST)")
                        }
                    }
                }
            }
        }

        // Allocation Bar
        if (holdings.isNotEmpty() && currentVal > 0.0) {
            item {
                val totalAbs = holdings.sumOf { abs(it.quantity) * (stockMap[it.symbol]?.price ?: it.avgPrice) }.coerceAtLeast(1.0)
                Surface(
                    color = tc.card,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Allocation", style = MaterialTheme.typography.labelMedium, color = tc.muted)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                        ) {
                            holdings.forEachIndexed { idx, pos ->
                                val weight = ((abs(pos.quantity) * (stockMap[pos.symbol]?.price ?: pos.avgPrice)) / totalAbs)
                                    .toFloat().coerceAtLeast(0.02f)
                                Box(
                                    modifier = Modifier
                                        .weight(weight)
                                        .fillMaxSize()
                                        .background(AllocationPalette[idx % AllocationPalette.size])
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            holdings.take(4).forEachIndexed { idx, pos ->
                                val pct = ((abs(pos.quantity) * (stockMap[pos.symbol]?.price ?: pos.avgPrice)) / totalAbs) * 100.0
                                Text(
                                    text = "● ${pos.symbol} ${pct.toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AllocationPalette[idx % AllocationPalette.size]
                                )
                            }
                        }
                    }
                }
            }
        }

        if (holdings.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No open holdings yet.\nTap any stock in Watchlist to place a practice order.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tc.muted
                    )
                }
            }
        } else {
            items(holdings, key = { it.symbol }) { pos ->
                val ltp = stockMap[pos.symbol]?.price ?: pos.avgPrice
                val pnl = (ltp - pos.avgPrice) * pos.quantity
                val sideLabel = if (pos.quantity > 0) "BUY" else "SELL"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tc.card)
                        .clickable { onOpenStock(pos.symbol) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${pos.symbol} · ${pos.productType.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${pos.quantity} qty · Avg ${SimulatorEngine.formatInr(pos.avgPrice)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tc.muted
                        )
                        if (pos.stopLoss != null || pos.target != null) {
                            Text(
                                text = "SL ${pos.stopLoss?.let { SimulatorEngine.formatInr(it) } ?: "—"} · Tgt ${pos.target?.let { SimulatorEngine.formatInr(it) } ?: "—"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = SimulatorEngine.formatInr(ltp * abs(pos.quantity)),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = SimulatorEngine.formatSignedInr(pnl),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pnl >= 0) tc.up else tc.down
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    onShareTradeToChat(
                                        SharedTradeCard(pos.symbol, sideLabel, abs(pos.quantity), pos.avgPrice, pos.productType.label)
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("Share", fontSize = 11.sp)
                            }
                            TextButton(
                                onClick = { onExitPosition(pos.symbol) },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text("Exit", fontSize = 11.sp, color = tc.down)
                            }
                        }
                    }
                }
                HorizontalDivider(color = tc.line)
            }
        }
    }
}

@Composable
private fun OrdersContent(
    state: TradingUiState,
    onCancelOrder: (String) -> Unit,
    onShareTradeToChat: (SharedTradeCard) -> Unit
) {
    val tc = LocalTradingColors.current
    if (state.orders.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(40.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No orders placed today.\nOpen a stock and tap Buy or Sell to practice.",
                style = MaterialTheme.typography.bodyMedium,
                color = tc.muted
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        items(state.orders, key = { it.id }) { o ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tc.card)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = o.side.label,
                            color = if (o.side == OrderSide.BUY) tc.up else tc.down,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(o.symbol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = "${o.timeLabel} · ${o.orderType.label} · ${o.productType.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tc.muted
                    )
                    if (o.reasonTag.isNotBlank() || o.emotionTag.isNotBlank()) {
                        Text(
                            text = listOf(o.reasonTag, o.emotionTag).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${o.quantity} × ${SimulatorEngine.formatInr(o.price)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    when (o.status) {
                        OrderStatus.PENDING -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Pending ", style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                                Text(
                                    text = "Cancel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tc.down,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onCancelOrder(o.id) }
                                )
                            }
                        }
                        OrderStatus.REJECTED -> Text(
                            text = o.rejectReason ?: "Rejected",
                            style = MaterialTheme.typography.labelSmall,
                            color = tc.down
                        )
                        OrderStatus.CANCELLED -> Text("Cancelled", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                        OrderStatus.EXECUTED -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Executed · ", style = MaterialTheme.typography.labelSmall, color = tc.up)
                                Text(
                                    text = "Share",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable {
                                        onShareTradeToChat(
                                            SharedTradeCard(o.symbol, o.side.label, o.quantity, o.price, o.productType.label)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = tc.line)
        }
    }
}

@Composable
private fun AnalyticsContent(state: TradingUiState) {
    val tc = LocalTradingColors.current
    val a = state.analytics

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Equity Curve (Virtual ₹1,00,000 start)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    EquityCurveCanvas(points = a.equityCurve)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMiniCard("Realised P&L", SimulatorEngine.formatSignedInr(a.totalRealisedPnl), if (a.totalRealisedPnl >= 0) tc.up else tc.down, Modifier.weight(1f))
                KpiMiniCard("Unrealised P&L", SimulatorEngine.formatSignedInr(a.totalUnrealisedPnl), if (a.totalUnrealisedPnl >= 0) tc.up else tc.down, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMiniCard("Win Rate", String.format(Locale.US, "%.1f%% (%d closed)", a.winRatePct, a.closedTrades), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                KpiMiniCard("Max Drawdown", String.format(Locale.US, "%.2f%%", a.maxDrawdownPct), tc.down, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMiniCard("Avg Win / Loss", "${SimulatorEngine.formatInr(a.avgWin)} / ${SimulatorEngine.formatInr(a.avgLoss)}", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                KpiMiniCard("Total Charges", SimulatorEngine.formatInr(a.totalChargesPaid), tc.muted, Modifier.weight(1f))
            }
        }

        if (a.bestTrade != null || a.worstTrade != null) {
            item {
                Surface(color = tc.card, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Best & Worst Closed Trades", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        a.bestTrade?.let { bt ->
                            Text(
                                "Best: ${bt.symbol} (${SimulatorEngine.formatSignedInr(bt.realisedPnl)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = tc.up
                            )
                        }
                        a.worstTrade?.let { wt ->
                            Text(
                                "Worst: ${wt.symbol} (${SimulatorEngine.formatSignedInr(wt.realisedPnl)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = tc.down
                            )
                        }
                    }
                }
            }
        }

        if (a.perSymbol.isNotEmpty()) {
            item {
                Text("Per-Symbol Breakdown", style = MaterialTheme.typography.titleSmall, color = tc.muted)
            }
            items(a.perSymbol, key = { it.symbol }) { sb ->
                val net = sb.realisedPnl + sb.unrealisedPnl
                Surface(color = tc.card, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(sb.symbol, fontWeight = FontWeight.Bold)
                            Text("${sb.trades} trade(s)", style = MaterialTheme.typography.labelSmall, color = tc.muted)
                        }
                        Text(
                            text = SimulatorEngine.formatSignedInr(net),
                            color = if (net >= 0) tc.up else tc.down,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun KpiMiniCard(title: String, value: String, valueColor: Color, modifier: Modifier) {
    val tc = LocalTradingColors.current
    Surface(color = tc.card, shape = RoundedCornerShape(13.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = tc.muted)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = valueColor)
        }
    }
}
