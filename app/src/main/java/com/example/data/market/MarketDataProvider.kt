package com.example.data.market

import android.util.Log
import com.example.BuildConfig
import com.example.domain.SimulatorEngine
import com.example.model.Candle
import com.example.model.DataSourceMode
import com.example.model.IndexItem
import com.example.model.MarketNewsItem
import com.example.model.ProviderStatus
import com.example.model.StockItem
import com.example.model.Timeframe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

private const val TAG = "MarketData"

interface MarketDataProvider {
    val providerName: String
    val isLiveOrDelayed: Boolean
    suspend fun fetchQuote(symbol: String): QuoteSnapshot?
    suspend fun fetchCandles(symbol: String, timeframe: Timeframe): List<Candle>?
    suspend fun fetchIndexQuote(yahooSymbol: String): QuoteSnapshot? = null
}

data class QuoteSnapshot(
    val price: Double,
    val prevClose: Double,
    val providerLabel: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

private interface YahooChartApi {
    @GET("v8/finance/chart/{symbol}")
    suspend fun getChart(
        @Path("symbol") symbol: String,
        @Query("interval") interval: String,
        @Query("range") range: String
    ): okhttp3.ResponseBody
}

private interface TwelveDataApi {
    @GET("quote")
    suspend fun getQuote(
        @Query("symbol") symbol: String,
        @Query("apikey") apiKey: String
    ): okhttp3.ResponseBody

    @GET("time_series")
    suspend fun getTimeSeries(
        @Query("symbol") symbol: String,
        @Query("interval") interval: String,
        @Query("outputsize") outputSize: Int,
        @Query("apikey") apiKey: String
    ): okhttp3.ResponseBody
}

private interface FinnhubApi {
    @GET("quote")
    suspend fun getQuote(
        @Query("symbol") symbol: String,
        @Query("token") token: String
    ): okhttp3.ResponseBody
}

/**
 * Provider 1: Yahoo Finance public v8 chart endpoint (no key required, delayed NSE `.NS` quotes & candles).
 */
class YahooFinanceProvider(private val okHttp: OkHttpClient) : MarketDataProvider {
    override val providerName: String = "Yahoo Finance (Delayed)"
    override val isLiveOrDelayed: Boolean = true

    private val api: YahooChartApi = Retrofit.Builder()
        .baseUrl("https://query1.finance.yahoo.com/")
        .client(okHttp)
        .build()
        .create(YahooChartApi::class.java)

    private val istZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val hmFmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = istZone }
    private val dayFmt = SimpleDateFormat("d MMM", Locale.US).apply { timeZone = istZone }

    override suspend fun fetchQuote(symbol: String): QuoteSnapshot? = fetchRawQuote("$symbol.NS")

    override suspend fun fetchIndexQuote(yahooSymbol: String): QuoteSnapshot? = fetchRawQuote(yahooSymbol)

    private suspend fun fetchRawQuote(yahooTicker: String): QuoteSnapshot? = withContext(Dispatchers.IO) {
        try {
            val raw = api.getChart(yahooTicker, "5m", "1d").string()
            val root = JSONObject(raw)
            val result = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
            val meta = result.getJSONObject("meta")
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            val prev = meta.optDouble("chartPreviousClose", meta.optDouble("previousClose", price))
            if (price.isNaN() || price <= 0.0) return@withContext null
            QuoteSnapshot(
                price = SimulatorEngine.roundTick(price),
                prevClose = SimulatorEngine.roundTick(if (prev.isNaN() || prev <= 0.0) price else prev),
                providerLabel = "Yahoo Delayed"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Yahoo quote failed for $yahooTicker: ${e.message}")
            null
        }
    }

    override suspend fun fetchCandles(symbol: String, timeframe: Timeframe): List<Candle>? = withContext(Dispatchers.IO) {
        try {
            val raw = api.getChart("$symbol.NS", timeframe.yahooInterval, timeframe.yahooRange).string()
            val root = JSONObject(raw)
            val result = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
            val timestamps = result.optJSONArray("timestamp") ?: return@withContext null
            val quoteObj = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
            val opens = quoteObj.getJSONArray("open")
            val highs = quoteObj.getJSONArray("high")
            val lows = quoteObj.getJSONArray("low")
            val closes = quoteObj.getJSONArray("close")
            val volumes = quoteObj.getJSONArray("volume")

            val out = mutableListOf<Candle>()
            var lastDateStr = ""
            for (i in 0 until timestamps.length()) {
                val o = opens.optDouble(i, Double.NaN)
                val h = highs.optDouble(i, Double.NaN)
                val l = lows.optDouble(i, Double.NaN)
                val c = closes.optDouble(i, Double.NaN)
                if (o.isNaN() || h.isNaN() || l.isNaN() || c.isNaN() || c <= 0.0) continue
                val vol = volumes.optLong(i, 10_000L).coerceAtLeast(1L)
                val dt = Date(timestamps.getLong(i) * 1000L)
                val dateLabel = dayFmt.format(dt)
                val timeLabel = if (timeframe == Timeframe.D1) dateLabel else hmFmt.format(dt)
                val isNewDay = timeframe != Timeframe.D1 && lastDateStr.isNotEmpty() && dateLabel != lastDateStr
                lastDateStr = dateLabel
                out.add(
                    Candle(
                        open = SimulatorEngine.roundTick(o),
                        high = max(SimulatorEngine.roundTick(h), max(o, c)),
                        low = min(SimulatorEngine.roundTick(l), min(o, c)),
                        close = SimulatorEngine.roundTick(c),
                        volume = vol,
                        index = out.size,
                        minuteOfDay = 555 + (out.size * timeframe.stepMinutes) % 375,
                        timeLabel = timeLabel,
                        dateLabel = dateLabel,
                        isNewDay = isNewDay
                    )
                )
            }
            out.takeLast(220).takeIf { it.size >= 25 }
        } catch (e: Exception) {
            Log.w(TAG, "Yahoo candles failed for $symbol: ${e.message}")
            null
        }
    }

    suspend fun fetchLiveNews(): List<MarketNewsItem>? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://query1.finance.yahoo.com/v1/finance/search?q=NIFTY%20NSE%20India&newsCount=6")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val newsArr = JSONObject(body).optJSONArray("news") ?: return@withContext null
                val items = mutableListOf<MarketNewsItem>()
                for (i in 0 until newsArr.length()) {
                    val obj = newsArr.getJSONObject(i)
                    val title = obj.optString("title").trim()
                    val pub = obj.optString("publisher", "Market Wire")
                    if (title.isNotEmpty()) {
                        items.add(MarketNewsItem(title = title, source = "$pub · Delayed", timeAgo = "Live feed", isDemo = false))
                    }
                }
                items.takeIf { it.isNotEmpty() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Yahoo news fetch failed: ${e.message}")
            null
        }
    }
}

/**
 * Provider 2: Twelve Data API (activated when TWELVE_DATA_API_KEY is supplied via AI Studio Secrets).
 */
class TwelveDataProvider(private val okHttp: OkHttpClient) : MarketDataProvider {
    override val providerName: String = "Twelve Data"
    override val isLiveOrDelayed: Boolean = true

    private val apiKey: String get() = BuildConfig.TWELVE_DATA_API_KEY.trim()
    val isConfigured: Boolean get() = apiKey.isNotEmpty() && !apiKey.startsWith("YOUR_")

    private val api: TwelveDataApi = Retrofit.Builder()
        .baseUrl("https://api.twelvedata.com/")
        .client(okHttp)
        .build()
        .create(TwelveDataApi::class.java)

    override suspend fun fetchQuote(symbol: String): QuoteSnapshot? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        try {
            val raw = api.getQuote("$symbol:NSE", apiKey).string()
            val json = JSONObject(raw)
            if (json.optString("status") == "error") return@withContext null
            val close = json.optString("close").toDoubleOrNull() ?: return@withContext null
            val prev = json.optString("previous_close").toDoubleOrNull() ?: close
            QuoteSnapshot(
                price = SimulatorEngine.roundTick(close),
                prevClose = SimulatorEngine.roundTick(prev),
                providerLabel = "Twelve Data"
            )
        } catch (e: Exception) {
            Log.w(TAG, "TwelveData quote error for $symbol: ${e.message}")
            null
        }
    }

    override suspend fun fetchCandles(symbol: String, timeframe: Timeframe): List<Candle>? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        try {
            val interval = when (timeframe) {
                Timeframe.M1 -> "1min"
                Timeframe.M5 -> "5min"
                Timeframe.M15 -> "15min"
                Timeframe.D1 -> "1day"
            }
            val raw = api.getTimeSeries("$symbol:NSE", interval, 120, apiKey).string()
            val values = JSONObject(raw).optJSONArray("values") ?: return@withContext null
            val out = mutableListOf<Candle>()
            for (i in values.length() - 1 downTo 0) {
                val item = values.getJSONObject(i)
                val o = item.optString("open").toDoubleOrNull() ?: continue
                val h = item.optString("high").toDoubleOrNull() ?: continue
                val l = item.optString("low").toDoubleOrNull() ?: continue
                val c = item.optString("close").toDoubleOrNull() ?: continue
                val v = item.optString("volume").toLongOrNull() ?: 10_000L
                val dtStr = item.optString("datetime", "")
                val timePart = dtStr.substringAfter(" ", dtStr).take(5)
                val datePart = dtStr.substringBefore(" ").takeLast(5)
                out.add(
                    Candle(
                        open = o,
                        high = h,
                        low = l,
                        close = c,
                        volume = v.coerceAtLeast(1L),
                        index = out.size,
                        minuteOfDay = 555 + (out.size * timeframe.stepMinutes) % 375,
                        timeLabel = if (timeframe == Timeframe.D1) datePart else timePart,
                        dateLabel = datePart
                    )
                )
            }
            out.takeIf { it.size >= 25 }
        } catch (e: Exception) {
            Log.w(TAG, "TwelveData candles error for $symbol: ${e.message}")
            null
        }
    }
}

/**
 * Provider 3: Finnhub API (activated when FINNHUB_API_KEY is supplied via AI Studio Secrets).
 */
class FinnhubProvider(private val okHttp: OkHttpClient) : MarketDataProvider {
    override val providerName: String = "Finnhub"
    override val isLiveOrDelayed: Boolean = true

    private val apiKey: String get() = BuildConfig.FINNHUB_API_KEY.trim()
    val isConfigured: Boolean get() = apiKey.isNotEmpty() && !apiKey.startsWith("YOUR_")

    private val api: FinnhubApi = Retrofit.Builder()
        .baseUrl("https://finnhub.io/api/v1/")
        .client(okHttp)
        .build()
        .create(FinnhubApi::class.java)

    override suspend fun fetchQuote(symbol: String): QuoteSnapshot? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        try {
            val raw = api.getQuote("$symbol.NS", apiKey).string()
            val json = JSONObject(raw)
            val c = json.optDouble("c", 0.0)
            val pc = json.optDouble("pc", c)
            if (c <= 0.0) return@withContext null
            QuoteSnapshot(
                price = SimulatorEngine.roundTick(c),
                prevClose = SimulatorEngine.roundTick(if (pc > 0.0) pc else c),
                providerLabel = "Finnhub"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Finnhub quote error for $symbol: ${e.message}")
            null
        }
    }

    override suspend fun fetchCandles(symbol: String, timeframe: Timeframe): List<Candle>? = null
}

/**
 * Coordinates multi-provider fetching with 15-45s response caching, exponential backoff on failure,
 * and automatic silent fallback to the local simulator.
 */
class MarketDataRepository {

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", "Mozilla/5.0 (Android; XAKHILENDRAPro)")
                .build()
            chain.proceed(req)
        }
        .build()

    private val yahooProvider = YahooFinanceProvider(okHttp)
    private val twelveDataProvider = TwelveDataProvider(okHttp)
    private val finnhubProvider = FinnhubProvider(okHttp)

    private data class CacheEntry<T>(val data: T, val expiresAtMs: Long)

    private val quoteCache = ConcurrentHashMap<String, CacheEntry<QuoteSnapshot>>()
    private val candleCache = ConcurrentHashMap<String, CacheEntry<List<Candle>>>()

    private var consecutiveFailures = 0
    private var nextAllowedRetryMs = 0L

    private fun orderedProviders(): List<MarketDataProvider> = buildList {
        if (twelveDataProvider.isConfigured) add(twelveDataProvider)
        if (finnhubProvider.isConfigured) add(finnhubProvider)
        add(yahooProvider)
    }

    suspend fun refreshStocksIfLive(
        mode: DataSourceMode,
        currentStocks: List<StockItem>,
        symbolsToRefresh: List<String>
    ): Pair<List<StockItem>, ProviderStatus> {
        if (mode == DataSourceMode.SIMULATED) {
            return currentStocks to ProviderStatus(
                mode = DataSourceMode.SIMULATED,
                activeProvider = "Simulated",
                isLiveOrDelayed = false,
                isFallbackActive = false,
                statusNote = "Simulated market · Virtual money only"
            )
        }

        val now = System.currentTimeMillis()
        if (now < nextAllowedRetryMs) {
            return currentStocks to ProviderStatus(
                mode = mode,
                activeProvider = "Simulated (Fallback)",
                isLiveOrDelayed = false,
                isFallbackActive = true,
                statusNote = "Using simulated data · Retrying live feed shortly"
            )
        }

        var hits = 0
        var providerUsed = "Yahoo Delayed"
        val updatedMap = HashMap<String, QuoteSnapshot>()

        for (sym in symbolsToRefresh.take(8)) {
            val cached = quoteCache[sym]
            if (cached != null && now < cached.expiresAtMs) {
                updatedMap[sym] = cached.data
                providerUsed = cached.data.providerLabel
                hits++
                continue
            }
            var fetched: QuoteSnapshot? = null
            for (provider in orderedProviders()) {
                fetched = provider.fetchQuote(sym)
                if (fetched != null) break
            }
            if (fetched != null) {
                quoteCache[sym] = CacheEntry(fetched, now + 20_000L)
                updatedMap[sym] = fetched
                providerUsed = fetched.providerLabel
                hits++
            }
        }

        if (hits == 0) {
            consecutiveFailures++
            val backoffMs = (10_000L * (1L shl min(consecutiveFailures, 3))).coerceAtMost(60_000L)
            nextAllowedRetryMs = now + backoffMs
            return currentStocks to ProviderStatus(
                mode = mode,
                activeProvider = "Simulated (Fallback)",
                isLiveOrDelayed = false,
                isFallbackActive = true,
                statusNote = "Using simulated data · Live API unavailable",
                lastSyncedMs = now
            )
        }

        consecutiveFailures = 0
        val merged = currentStocks.map { stock ->
            val q = updatedMap[stock.symbol]
            if (q != null) {
                stock.copy(
                    price = q.price,
                    prevClose = q.prevClose,
                    sparkline = (stock.sparkline.takeLast(14) + q.price),
                    providerLabel = q.providerLabel,
                    updatedAtMs = q.updatedAtMs
                )
            } else stock
        }
        return merged to ProviderStatus(
            mode = mode,
            activeProvider = providerUsed,
            isLiveOrDelayed = true,
            isFallbackActive = false,
            statusNote = "$providerUsed · ${SimulatorEngine.currentIstTimeLabel(now)} IST · Paper trading",
            lastSyncedMs = now
        )
    }

    suspend fun refreshIndicesIfLive(mode: DataSourceMode, indices: List<IndexItem>): List<IndexItem> {
        if (mode == DataSourceMode.SIMULATED || System.currentTimeMillis() < nextAllowedRetryMs) return indices
        return indices.map { idx ->
            val key = "IDX_${idx.id}"
            val now = System.currentTimeMillis()
            val cached = quoteCache[key]
            val q = if (cached != null && now < cached.expiresAtMs) {
                cached.data
            } else {
                yahooProvider.fetchIndexQuote(idx.yahooSymbol)?.also {
                    quoteCache[key] = CacheEntry(it, now + 30_000L)
                }
            }
            if (q != null) idx.copy(value = q.price, prevClose = q.prevClose, providerLabel = q.providerLabel)
            else idx
        }
    }

    suspend fun fetchCandlesIfLive(
        mode: DataSourceMode,
        stock: StockItem,
        timeframe: Timeframe
    ): List<Candle>? {
        if (mode == DataSourceMode.SIMULATED) return null
        val key = "${stock.symbol}_${timeframe.label}"
        val now = System.currentTimeMillis()
        candleCache[key]?.let { if (now < it.expiresAtMs) return it.data }
        for (provider in orderedProviders()) {
            val fetched = provider.fetchCandles(stock.symbol, timeframe)
            if (fetched != null) {
                candleCache[key] = CacheEntry(fetched, now + 45_000L)
                return fetched
            }
        }
        return null
    }

    suspend fun fetchNews(mode: DataSourceMode): List<MarketNewsItem> {
        if (mode == DataSourceMode.LIVE_DELAYED) {
            yahooProvider.fetchLiveNews()?.let { return it }
        }
        return SimulatorEngine.demoNews()
    }
}
