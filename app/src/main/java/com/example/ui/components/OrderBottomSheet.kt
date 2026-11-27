package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.ChargesCalculator
import com.example.domain.SimulatorEngine
import com.example.model.OrderSide
import com.example.model.OrderType
import com.example.model.ProductType
import com.example.model.StockItem
import com.example.ui.theme.LocalTradingColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OrderBottomSheet(
    stock: StockItem,
    initialSide: OrderSide,
    availableFunds: Double,
    onDismiss: () -> Unit,
    onSubmitOrder: (
        side: OrderSide,
        quantity: Int,
        orderType: OrderType,
        productType: ProductType,
        limitOrTriggerPrice: Double?,
        targetPrice: Double?,
        stopLossPrice: Double?,
        trailingOffset: Double?,
        reasonTag: String,
        emotionTag: String
    ) -> Unit
) {
    val tc = LocalTradingColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var side by remember { mutableStateOf(initialSide) }
    var productType by remember { mutableStateOf(ProductType.DELIVERY) }
    var orderType by remember { mutableStateOf(OrderType.MARKET) }
    var qtyText by remember { mutableStateOf("1") }
    var limitPriceText by remember { mutableStateOf(String.format(Locale.US, "%.2f", stock.price)) }
    var targetPriceText by remember {
        mutableStateOf(String.format(Locale.US, "%.2f", stock.price * if (initialSide == OrderSide.BUY) 1.03 else 0.97))
    }
    var stopLossText by remember {
        mutableStateOf(String.format(Locale.US, "%.2f", stock.price * if (initialSide == OrderSide.BUY) 0.98 else 1.02))
    }
    var trailingOffsetText by remember {
        mutableStateOf(String.format(Locale.US, "%.2f", (stock.price * 0.015).coerceAtLeast(1.0)))
    }
    var reasonTag by remember { mutableStateOf("Breakout") }
    var emotionTag by remember { mutableStateOf("Calm") }

    val qty = qtyText.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val refPrice = if (orderType in setOf(OrderType.LIMIT, OrderType.SL, OrderType.GTT)) {
        limitPriceText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: stock.price
    } else stock.price

    val charges = ChargesCalculator.estimate(side, qty, refPrice, orderType, productType)
    val requiredMargin = (qty * refPrice * productType.marginMultiplier) + charges.totalCharges

    val reasonOptions = listOf("Breakout", "Pullback", "RSI Reversal", "Trend Follow", "News")
    val emotionOptions = listOf("Calm", "Confident", "FOMO", "Cautious")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tc.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "${side.label} ${stock.symbol}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "NSE · ${stock.providerLabel} · Paper trading",
                        style = MaterialTheme.typography.labelMedium,
                        color = tc.muted
                    )
                }
                Text(
                    text = SimulatorEngine.formatInr(stock.price),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (stock.isUp) tc.up else tc.down
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // BUY / SELL switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(tc.bg)
                    .padding(3.dp)
            ) {
                OrderSide.entries.forEach { s ->
                    val selected = side == s
                    val activeCol = if (s == OrderSide.BUY) tc.up else tc.down
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) activeCol else Color.Transparent)
                            .clickable { side = s }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = s.label,
                            color = if (selected) Color.White else tc.muted,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Delivery vs Intraday (4x margin + 3:15 PM IST auto square-off)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(tc.bg)
                    .padding(3.dp)
            ) {
                ProductType.entries.forEach { prod ->
                    val selected = productType == prod
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) tc.card else Color.Transparent)
                            .clickable { productType = prod }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (prod == ProductType.INTRADAY) "Intraday (4×)" else "Delivery (CNC)",
                            color = if (selected) MaterialTheme.colorScheme.onSurface else tc.muted,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quantity + Quick pills
            OutlinedTextField(
                value = qtyText,
                onValueChange = { qtyText = it.filter { ch -> ch.isDigit() }.take(6) },
                label = { Text("Quantity") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("order_qty_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 5, 10, 25, 50).forEach { delta ->
                    Surface(
                        color = tc.bg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable {
                            qtyText = ((qtyText.toIntOrNull() ?: 0) + delta).toString()
                        }
                    ) {
                        Text(
                            text = "+$delta",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text("Order type", style = MaterialTheme.typography.labelMedium, color = tc.muted)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OrderType.entries.forEach { ot ->
                    FilterChip(
                        selected = orderType == ot,
                        onClick = { orderType = ot },
                        label = { Text(ot.label, fontSize = 12.sp) }
                    )
                }
            }

            if (orderType in setOf(OrderType.LIMIT, OrderType.SL, OrderType.GTT)) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = limitPriceText,
                    onValueChange = { limitPriceText = it },
                    label = { Text(if (orderType == OrderType.LIMIT) "Limit Price (₹)" else "Trigger Price (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (orderType == OrderType.BRACKET) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetPriceText,
                        onValueChange = { targetPriceText = it },
                        label = { Text("Target (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = stopLossText,
                        onValueChange = { stopLossText = it },
                        label = { Text("Stop-Loss (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (orderType == OrderType.TRAILING_SL) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = trailingOffsetText,
                    onValueChange = { trailingOffsetText = it },
                    label = { Text("Trailing Stop-Loss Offset (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text("Journal tags (optional)", style = MaterialTheme.typography.labelMedium, color = tc.muted)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                reasonOptions.forEach { tag ->
                    FilterChip(
                        selected = reasonTag == tag,
                        onClick = { reasonTag = tag },
                        label = { Text(tag, fontSize = 11.sp) }
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                emotionOptions.forEach { emo ->
                    FilterChip(
                        selected = emotionTag == emo,
                        onClick = { emotionTag = emo },
                        label = { Text(emo, fontSize = 11.sp) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = tc.bg,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    SummaryLine("Required margin", SimulatorEngine.formatInr(requiredMargin), bold = true)
                    SummaryLine("Available virtual funds", SimulatorEngine.formatInr(availableFunds))
                    HorizontalDivider(color = tc.line, modifier = Modifier.padding(vertical = 2.dp))
                    SummaryLine(
                        "Est. NSE charges (Brk+STT+GST)",
                        SimulatorEngine.formatInr(charges.totalCharges)
                    )
                    if (orderType == OrderType.MARKET) {
                        SummaryLine("Est. market slippage (~0.03%)", SimulatorEngine.formatInr(charges.slippageAmount))
                    }
                    if (productType == ProductType.INTRADAY) {
                        Text(
                            text = "Intraday uses 4× margin and auto squares off at 3:15 PM IST.",
                            style = MaterialTheme.typography.labelSmall,
                            color = tc.muted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = {
                    onSubmitOrder(
                        side,
                        qty,
                        orderType,
                        productType,
                        limitPriceText.toDoubleOrNull(),
                        if (orderType == OrderType.BRACKET) targetPriceText.toDoubleOrNull() else null,
                        if (orderType == OrderType.BRACKET) stopLossText.toDoubleOrNull() else null,
                        if (orderType == OrderType.TRAILING_SL) trailingOffsetText.toDoubleOrNull() else null,
                        reasonTag,
                        emotionTag
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (side == OrderSide.BUY) tc.up else tc.down,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_order_button")
            ) {
                Text(
                    text = "${if (side == OrderSide.BUY) "Buy" else "Sell"} ${stock.symbol} (Paper)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Paper trading · Not investment advice",
                style = MaterialTheme.typography.labelSmall,
                color = tc.muted,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, bold: Boolean = false) {
    val tc = LocalTradingColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = tc.muted)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        )
    }
}
