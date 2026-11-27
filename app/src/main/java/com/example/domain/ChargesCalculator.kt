package com.example.domain

import com.example.model.AnalyticsSummary
import com.example.model.ChargesBreakdown
import com.example.model.EquityPoint
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.OrderType
import com.example.model.Position
import com.example.model.ProductType
import com.example.model.StockItem
import com.example.model.SymbolBreakdown
import com.example.model.TradeOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

object ChargesCalculator {

    const val STARTING_CAPITAL = 100_000.0

    /**
     * Computes realistic NSE equity paper-trading charges & simulated market slippage.
     */
    fun estimate(
        side: OrderSide,
        quantity: Int,
        price: Double,
        orderType: OrderType,
        productType: ProductType
    ): ChargesBreakdown {
        val turnover = max(0.0, quantity * price)
        val brokerage = when (productType) {
            ProductType.DELIVERY -> 0.0
            ProductType.INTRADAY -> min(20.0, turnover * 0.0003)
        }
        val stt = when (productType) {
            ProductType.DELIVERY -> turnover * 0.001
            ProductType.INTRADAY -> if (side == OrderSide.SELL) turnover * 0.00025 else 0.0
        }
        val exchangeTxn = turnover * 0.0000325
        val sebiFee = turnover * 0.000001
        val gst = (brokerage + exchangeTxn + sebiFee) * 0.18
        val stampDuty = if (side == OrderSide.BUY) {
            turnover * if (productType == ProductType.DELIVERY) 0.00015 else 0.00003
        } else 0.0

        val slippagePct = if (orderType == OrderType.MARKET) 0.0003 else 0.0
        val slippageAmt = round2(turnover * slippagePct)

        return ChargesBreakdown(
            turnover = round2(turnover),
            brokerage = round2(brokerage),
            stt = round2(stt),
            exchangeTxn = round2(exchangeTxn),
            sebiFee = round2(sebiFee),
            gst = round2(gst),
            stampDuty = round2(stampDuty),
            slippageAmount = slippageAmt
        )
    }

    fun applySlippagePrice(side: OrderSide, rawPrice: Double, orderType: OrderType): Double {
        if (orderType != OrderType.MARKET) return rawPrice
        val factor = if (side == OrderSide.BUY) 1.0003 else 0.9997
        return SimulatorEngine.roundTick(rawPrice * factor)
    }

    fun computePositionSize(capital: Double, riskPct: Double, entryPrice: Double, stopLossPrice: Double): Pair<Double, Int> {
        if (capital <= 0 || riskPct <= 0 || entryPrice <= 0 || stopLossPrice <= 0) return 0.0 to 0
        val riskBudget = capital * (riskPct / 100.0)
        val perShareRisk = abs(entryPrice - stopLossPrice)
        if (perShareRisk <= 0.001) return riskBudget to 0
        val qty = (riskBudget / perShareRisk).toInt().coerceAtLeast(0)
        return round2(riskBudget) to qty
    }

    fun computeAnalytics(
        orders: List<TradeOrder>,
        positions: Map<String, Position>,
        stocks: List<StockItem>,
        availableFunds: Double
    ): AnalyticsSummary {
        val executed = orders.filter { it.status == OrderStatus.EXECUTED }.sortedBy { it.createdAtMs }
        val stockMap = stocks.associateBy { it.symbol }

        val realisedTotal = executed.sumOf { it.realisedPnl }
        val chargesTotal = executed.sumOf { it.charges }
        val unrealisedTotal = positions.values.filter { it.quantity != 0 }.sumOf { pos ->
            val ltp = stockMap[pos.symbol]?.price ?: pos.avgPrice
            (ltp - pos.avgPrice) * pos.quantity
        }

        val closingTrades = executed.filter { abs(it.realisedPnl) > 0.001 }
        val wins = closingTrades.filter { it.realisedPnl > 0 }
        val losses = closingTrades.filter { it.realisedPnl < 0 }
        val winRate = if (closingTrades.isNotEmpty()) (wins.size * 100.0) / closingTrades.size else 0.0
        val avgWin = if (wins.isNotEmpty()) wins.map { it.realisedPnl }.average() else 0.0
        val avgLoss = if (losses.isNotEmpty()) losses.map { it.realisedPnl }.average() else 0.0

        val bestTrade = closingTrades.maxByOrNull { it.realisedPnl }
        val worstTrade = closingTrades.minByOrNull { it.realisedPnl }

        // Build equity curve & max drawdown
        val curve = mutableListOf(EquityPoint("Start", STARTING_CAPITAL))
        var runningEquity = STARTING_CAPITAL
        var peak = STARTING_CAPITAL
        var maxDdPct = 0.0
        executed.forEachIndexed { idx, ord ->
            runningEquity += ord.realisedPnl - ord.charges
            if (runningEquity > peak) peak = runningEquity
            val dd = if (peak > 0) ((peak - runningEquity) / peak) * 100.0 else 0.0
            if (dd > maxDdPct) maxDdPct = dd
            curve.add(EquityPoint("#${idx + 1}", round2(runningEquity)))
        }
        val currentPortfolioValue = positions.values.filter { it.quantity != 0 }.sumOf { pos ->
            val ltp = stockMap[pos.symbol]?.price ?: pos.avgPrice
            if (pos.quantity > 0) pos.quantity * ltp
            else (2 * abs(pos.quantity) * pos.avgPrice) - (abs(pos.quantity) * ltp)
        }
        val liveEquity = availableFunds + currentPortfolioValue
        curve.add(EquityPoint("Now", round2(liveEquity)))

        val allSymbols = (executed.map { it.symbol } + positions.keys).distinct()
        val perSymbol = allSymbols.map { sym ->
            val symOrders = executed.filter { it.symbol == sym }
            val pos = positions[sym]
            val unreal = if (pos != null && pos.quantity != 0) {
                val ltp = stockMap[sym]?.price ?: pos.avgPrice
                (ltp - pos.avgPrice) * pos.quantity
            } else 0.0
            SymbolBreakdown(
                symbol = sym,
                trades = symOrders.size,
                realisedPnl = round2(symOrders.sumOf { it.realisedPnl }),
                unrealisedPnl = round2(unreal)
            )
        }.sortedByDescending { abs(it.realisedPnl + it.unrealisedPnl) }

        return AnalyticsSummary(
            totalRealisedPnl = round2(realisedTotal),
            totalUnrealisedPnl = round2(unrealisedTotal),
            totalChargesPaid = round2(chargesTotal),
            totalTrades = executed.size,
            closedTrades = closingTrades.size,
            winRatePct = round2(winRate),
            avgWin = round2(avgWin),
            avgLoss = round2(avgLoss),
            maxDrawdownPct = round2(maxDdPct),
            bestTrade = bestTrade,
            worstTrade = worstTrade,
            equityCurve = curve,
            perSymbol = perSymbol
        )
    }

    fun exportJournalCsv(orders: List<TradeOrder>): String {
        val sb = StringBuilder()
        sb.appendLine("Time,Symbol,Side,Qty,Price,OrderType,Product,Status,Charges,RealisedPnL,ReasonTag,EmotionTag,Note")
        orders.forEach { o ->
            sb.appendLine(
                listOf(
                    csvEsc(o.timeLabel),
                    csvEsc(o.symbol),
                    o.side.label,
                    o.quantity.toString(),
                    String.format(java.util.Locale.US, "%.2f", o.price),
                    o.orderType.label,
                    o.productType.label,
                    o.status.label,
                    String.format(java.util.Locale.US, "%.2f", o.charges),
                    String.format(java.util.Locale.US, "%.2f", o.realisedPnl),
                    csvEsc(o.reasonTag),
                    csvEsc(o.emotionTag),
                    csvEsc(o.note)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun csvEsc(raw: String): String {
        val safe = raw.replace("\"", "\"\"").replace("\n", " ")
        return "\"$safe\""
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToLong() / 100.0
}
