package com.example.model

enum class OrderSide(val label: String) { BUY("BUY"), SELL("SELL") }

enum class OrderType(val label: String) {
    MARKET("Market"),
    LIMIT("Limit"),
    SL("SL"),
    GTT("GTT"),
    BRACKET("Bracket"),
    TRAILING_SL("Trail SL")
}

enum class ProductType(val label: String, val marginMultiplier: Double) {
    DELIVERY("Delivery", 1.0),
    INTRADAY("Intraday", 0.25) // 4x simulated intraday leverage
}

enum class OrderStatus(val label: String) {
    PENDING("Pending"),
    EXECUTED("Executed"),
    REJECTED("Rejected"),
    CANCELLED("Cancelled")
}

data class ChargesBreakdown(
    val turnover: Double,
    val brokerage: Double,
    val stt: Double,
    val exchangeTxn: Double,
    val sebiFee: Double,
    val gst: Double,
    val stampDuty: Double,
    val slippageAmount: Double
) {
    val totalCharges: Double
        get() = brokerage + stt + exchangeTxn + sebiFee + gst + stampDuty
}

data class TradeOrder(
    val id: String,
    val symbol: String,
    val side: OrderSide,
    val quantity: Int,
    val price: Double,
    val triggerPrice: Double? = null,
    val targetPrice: Double? = null,
    val stopLossPrice: Double? = null,
    val trailingOffset: Double? = null,
    val orderType: OrderType = OrderType.MARKET,
    val productType: ProductType = ProductType.DELIVERY,
    val status: OrderStatus = OrderStatus.EXECUTED,
    val charges: Double = 0.0,
    val realisedPnl: Double = 0.0,
    val reasonTag: String = "",
    val emotionTag: String = "",
    val note: String = "",
    val rejectReason: String? = null,
    val timeLabel: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class Position(
    val symbol: String,
    val quantity: Int,
    val avgPrice: Double,
    val productType: ProductType = ProductType.DELIVERY,
    val stopLoss: Double? = null,
    val target: Double? = null,
    val trailingOffset: Double? = null,
    val peakPrice: Double = avgPrice
)

data class EquityPoint(
    val label: String,
    val equity: Double
)

data class SymbolBreakdown(
    val symbol: String,
    val trades: Int,
    val realisedPnl: Double,
    val unrealisedPnl: Double
)

data class AnalyticsSummary(
    val totalRealisedPnl: Double,
    val totalUnrealisedPnl: Double,
    val totalChargesPaid: Double,
    val totalTrades: Int,
    val closedTrades: Int,
    val winRatePct: Double,
    val avgWin: Double,
    val avgLoss: Double,
    val maxDrawdownPct: Double,
    val bestTrade: TradeOrder?,
    val worstTrade: TradeOrder?,
    val equityCurve: List<EquityPoint>,
    val perSymbol: List<SymbolBreakdown>
)

data class LeaderboardEntry(
    val uid: String,
    val displayName: String,
    val avatarInitial: String,
    val returnPct: Double,
    val winRate: Double,
    val totalTrades: Int,
    val weekId: String,
    val updatedAtMs: Long = 0L
)
