package com.example.model

enum class Timeframe(val label: String, val stepMinutes: Int, val baseVolatility: Double, val yahooInterval: String, val yahooRange: String) {
    M1("1m", 1, 0.0006, "1m", "1d"),
    M5("5m", 5, 0.0013, "5m", "5d"),
    M15("15m", 15, 0.0022, "15m", "5d"),
    D1("1D", 375, 0.0110, "1d", "1y")
}

enum class ChartType(val label: String) {
    CANDLE("Candle"),
    HEIKIN_ASHI("Heikin Ashi"),
    LINE("Line"),
    AREA("Area")
}

enum class DrawingTool(val label: String) {
    NONE("Cursor"),
    HORIZONTAL_LINE("H-Line"),
    TRENDLINE("Trendline"),
    FIBONACCI("Fib")
}

enum class DataSourceMode(val label: String) {
    SIMULATED("Simulated (default)"),
    LIVE_DELAYED("Live / Delayed data")
}

data class StockItem(
    val symbol: String,
    val name: String,
    val sector: String,
    val price: Double,
    val prevClose: Double,
    val momentum: Double = 0.0,
    val sparkline: List<Double> = emptyList(),
    val providerLabel: String = "Simulated",
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val change: Double get() = price - prevClose
    val changePct: Double get() = if (prevClose > 0.0) (change / prevClose) * 100.0 else 0.0
    val isUp: Boolean get() = change >= 0.0
}

data class IndexItem(
    val id: String,
    val name: String,
    val yahooSymbol: String,
    val value: Double,
    val prevClose: Double,
    val providerLabel: String = "Simulated"
) {
    val change: Double get() = value - prevClose
    val changePct: Double get() = if (prevClose > 0.0) (change / prevClose) * 100.0 else 0.0
    val isUp: Boolean get() = change >= 0.0
}

data class Candle(
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long,
    val index: Int,
    val minuteOfDay: Int,
    val timeLabel: String,
    val dateLabel: String,
    val isNewDay: Boolean = false,
    val tickCount: Int = 0
)

data class ChartDrawing(
    val id: String,
    val symbol: String,
    val tool: DrawingTool,
    val priceStart: Double,
    val priceEnd: Double = priceStart,
    val indexStart: Int = 0,
    val indexEnd: Int = 0
)

data class PriceAlert(
    val id: String,
    val symbol: String,
    val targetPrice: Double,
    val triggerAbove: Boolean,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class NamedWatchlist(
    val id: String,
    val name: String,
    val symbols: List<String>
)

data class MarketNewsItem(
    val title: String,
    val source: String,
    val timeAgo: String,
    val isDemo: Boolean = true
)

data class IpoItem(
    val name: String,
    val priceBand: String,
    val dates: String,
    val applied: Boolean = false
)

data class OptionStrikeRow(
    val strike: Int,
    val callLtp: Double,
    val putLtp: Double,
    val isAtm: Boolean
)

data class SectorTile(
    val name: String,
    val avgChangePct: Double,
    val symbols: List<String>
)

data class ProviderStatus(
    val mode: DataSourceMode = DataSourceMode.SIMULATED,
    val activeProvider: String = "Simulated",
    val isLiveOrDelayed: Boolean = false,
    val isFallbackActive: Boolean = false,
    val statusNote: String = "Simulated market · Virtual money only",
    val lastSyncedMs: Long = System.currentTimeMillis()
)

data class TechnicalSignalSummary(
    val label: String,
    val isBullish: Boolean?,
    val rsi14: Double,
    val ma20: Double,
    val ema21: Double,
    val macdLine: Double,
    val macdSignal: Double,
    val vwap: Double,
    val supertrendUp: Boolean,
    val aboveMa20: Boolean
)
