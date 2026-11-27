package com.example.domain

import com.example.model.Candle
import com.example.model.IndexItem
import com.example.model.IpoItem
import com.example.model.MarketNewsItem
import com.example.model.OptionStrikeRow
import com.example.model.SectorTile
import com.example.model.StockItem
import com.example.model.Timeframe
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.random.Random

object SimulatorEngine {

    private val months = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val istZone: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    val sectorMap: Map<String, List<String>> = linkedMapOf(
        "Banks" to listOf("HDFCBANK", "ICICIBANK", "SBIN", "AXISBANK", "KOTAKBANK", "BAJFINANCE"),
        "IT" to listOf("TCS", "INFY", "WIPRO"),
        "Energy" to listOf("RELIANCE", "ONGC", "NTPC"),
        "Auto" to listOf("TATAMOTORS", "MARUTI"),
        "FMCG" to listOf("ITC", "HINDUNILVR", "ASIANPAINT"),
        "Pharma" to listOf("SUNPHARMA"),
        "Infra" to listOf("LT", "ADANIENT", "BHARTIARTL", "ZOMATO")
    )

    private val rawSeeds = listOf(
        Triple("RELIANCE", "Reliance Industries", 2945.0),
        Triple("TCS", "Tata Consultancy Services", 4120.0),
        Triple("HDFCBANK", "HDFC Bank", 1685.0),
        Triple("INFY", "Infosys", 1842.0),
        Triple("ICICIBANK", "ICICI Bank", 1248.0),
        Triple("SBIN", "State Bank of India", 812.0),
        Triple("ITC", "ITC Ltd", 468.0),
        Triple("TATAMOTORS", "Tata Motors", 985.0),
        Triple("BHARTIARTL", "Bharti Airtel", 1620.0),
        Triple("ADANIENT", "Adani Enterprises", 2510.0),
        Triple("WIPRO", "Wipro", 296.0),
        Triple("ZOMATO", "Zomato", 248.0),
        Triple("LT", "Larsen & Toubro", 3580.0),
        Triple("MARUTI", "Maruti Suzuki", 12450.0),
        Triple("SUNPHARMA", "Sun Pharma", 1710.0),
        Triple("AXISBANK", "Axis Bank", 1175.0),
        Triple("KOTAKBANK", "Kotak Mahindra Bank", 1790.0),
        Triple("HINDUNILVR", "Hindustan Unilever", 2380.0),
        Triple("ASIANPAINT", "Asian Paints", 2420.0),
        Triple("NTPC", "NTPC", 372.0),
        Triple("ONGC", "ONGC", 268.0),
        Triple("BAJFINANCE", "Bajaj Finance", 7050.0)
    )

    fun initialStocks(rng: Random = Random(42)): List<StockItem> {
        return rawSeeds.map { (sym, name, basePrice) ->
            val sector = sectorMap.entries.firstOrNull { sym in it.value }?.key ?: "Equities"
            val prev = roundTick(basePrice * (1.0 + (rng.nextDouble() - 0.5) * 0.03))
            val spark = buildSparkline(prev, basePrice, rng)
            StockItem(
                symbol = sym,
                name = name,
                sector = sector,
                price = basePrice,
                prevClose = prev,
                sparkline = spark,
                providerLabel = "Simulated"
            )
        }
    }

    fun initialIndices(): List<IndexItem> = listOf(
        IndexItem("nifty", "NIFTY 50", "^NSEI", 24850.40, 24710.00),
        IndexItem("sensex", "SENSEX", "^BSESN", 81420.70, 80980.00),
        IndexItem("banknifty", "BANK NIFTY", "^NSEBANK", 52310.15, 51980.00)
    )

    fun demoIpos(): List<IpoItem> = listOf(
        IpoItem("Nova Renewables", "₹285–300", "28–30 Oct"),
        IpoItem("SwiftKart Ltd", "₹112–118", "30 Oct–1 Nov"),
        IpoItem("Bharat Aerotech", "₹540–567", "3–5 Nov")
    )

    fun demoNews(): List<MarketNewsItem> = listOf(
        MarketNewsItem("Nifty holds above key support as banks lead gains", "Markets (Demo)", "10 min ago", true),
        MarketNewsItem("RBI keeps repo rate unchanged, rate-sensitive sectors rally", "Economy (Demo)", "1 hr ago", true),
        MarketNewsItem("IT stocks consolidate amid global tech demand outlook", "Sector (Demo)", "2 hr ago", true),
        MarketNewsItem("Institutional inflows turn net positive after three sessions", "Flows (Demo)", "3 hr ago", true),
        MarketNewsItem("Crude eases, oil marketing and paint stocks advance", "Commodities (Demo)", "5 hr ago", true)
    )

    fun roundTick(value: Double): Double = (value * 20.0).roundToLong() / 20.0

    private fun buildSparkline(prev: Double, current: Double, rng: Random): List<Double> {
        val points = mutableListOf(prev)
        var p = prev
        for (i in 1..11) {
            val targetBlend = prev + (current - prev) * (i / 12.0)
            p = roundTick(targetBlend * (1.0 + (rng.nextDouble() - 0.5) * 0.006))
            points.add(max(1.0, p))
        }
        points.add(current)
        return points
    }

    private fun nextGaussian(rng: Random): Double {
        var u = 0.0
        while (u == 0.0) u = rng.nextDouble()
        val v = rng.nextDouble()
        return sqrt(-2.0 * ln(u)) * cos(2.0 * Math.PI * v)
    }

    private fun tradingDayOffset(daysBack: Int): Calendar {
        val cal = Calendar.getInstance(istZone)
        var count = 0
        while (count < daysBack) {
            cal.add(Calendar.DAY_OF_MONTH, -1)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            if (dow != Calendar.SATURDAY && dow != Calendar.SUNDAY) count++
        }
        while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
            cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
        ) {
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        return cal
    }

    private fun formatDay(cal: Calendar): String =
        "${cal.get(Calendar.DAY_OF_MONTH)} ${months[cal.get(Calendar.MONTH)]}"

    fun formatHm(minuteOfDay: Int): String {
        val h = (minuteOfDay / 60).coerceIn(0, 23)
        val m = (minuteOfDay % 60).coerceIn(0, 59)
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    /**
     * Generates 220 realistic NSE-style OHLCV candles matching the original
     * XAKHILENDRA Pro GARCH volatility & U-shaped intraday volume profile.
     */
    fun generateCandles(stock: StockItem, tf: Timeframe): List<Candle> {
        val rng = Random(stock.symbol.hashCode() * 31 + tf.ordinal * 997)
        val n = 220
        val b = tf.baseVolatility
        val step = tf.stepMinutes
        val pd = max(1, 375 / step)
        val isDaily = tf == Timeframe.D1
        val ld = (n - 1) / pd

        var p = 100.0
        var sg = b
        var tr = 0.0
        var r = 0.0
        val raw = ArrayList<Candle>(n)

        for (j in 0 until n) {
            val di = j / pd
            val pos = j % pd
            val nd = !isDaily && pos == 0 && j > 0
            sg = min(3.0 * b, max(0.45 * b, sqrt(0.04 * b * b + 0.14 * r * r + 0.82 * sg * sg)))
            tr = 0.96 * tr + 0.04 * nextGaussian(rng) * b * 0.9
            r = tr + sg * nextGaussian(rng)
            val gap = when {
                isDaily -> nextGaussian(rng) * b * 0.25
                nd -> nextGaussian(rng) * b * 2.0
                else -> nextGaussian(rng) * b * 0.06
            }
            val o = p * (1.0 + gap)
            val c = o * (1.0 + r)
            var hi = max(o, c)
            var lo = min(o, c)
            for (s in 1..5) {
                val q = o + (c - o) * s / 5.0 + o * sg * 0.5 * nextGaussian(rng) * sqrt((5.0 - s) / 5.0)
                hi = max(hi, q)
                lo = min(lo, q)
            }
            hi += o * sg * 0.3 * abs(nextGaussian(rng)) * rng.nextDouble()
            lo -= o * sg * 0.3 * abs(nextGaussian(rng)) * rng.nextDouble()

            val uf = if (isDaily) 1.0 else 1.0 + 1.3 * abs(pos.toDouble() / pd - 0.5).let { (it * 2.0).pow(2) }
            val stepScale = when (step) {
                1 -> 0.25
                15 -> 2.5
                else -> 1.0
            }
            val vol = (100_000.0 * uf * (0.6 + abs(r) / sg * 0.5) * exp(0.35 * nextGaussian(rng)) *
                (if (isDaily) pd * 0.9 else 1.0) * stepScale).roundToLong().coerceAtLeast(100L)

            val dt = if (isDaily) tradingDayOffset(n - 1 - j) else tradingDayOffset(ld - di)
            val minute = 555 + pos * step
            val ds = formatDay(dt)
            raw.add(
                Candle(
                    open = o,
                    high = hi,
                    low = lo,
                    close = c,
                    volume = vol,
                    index = j,
                    minuteOfDay = minute,
                    timeLabel = if (isDaily) ds else formatHm(minute),
                    dateLabel = ds,
                    isNewDay = nd
                )
            )
            p = c
        }

        val scale = stock.price / raw.last().close
        return raw.map { c ->
            val o = roundTick(c.open * scale)
            val cl = roundTick(c.close * scale)
            val h = max(roundTick(c.high * scale), max(o, cl))
            val l = min(roundTick(c.low * scale), min(o, cl))
            c.copy(open = o, high = h, low = l, close = cl)
        }
    }

    fun tickStocks(stocks: List<StockItem>, rng: Random = Random.Default): List<StockItem> {
        val now = System.currentTimeMillis()
        return stocks.map { s ->
            val m = s.momentum * 0.85 + (rng.nextDouble() - 0.5) * 0.0014
            val nextPrice = max(1.0, roundTick(s.price * (1.0 + m * 0.5 + (rng.nextDouble() - 0.5) * 0.0007)))
            val nextSpark = (s.sparkline.takeLast(14) + nextPrice)
            s.copy(
                price = nextPrice,
                momentum = m,
                sparkline = nextSpark,
                providerLabel = "Simulated",
                updatedAtMs = now
            )
        }
    }

    fun tickIndices(indices: List<IndexItem>, rng: Random = Random.Default): List<IndexItem> {
        return indices.map { idx ->
            val nextVal = idx.value * (1.0 + (rng.nextDouble() - 0.5) * 0.0004)
            idx.copy(value = (nextVal * 100.0).roundToLong() / 100.0, providerLabel = "Simulated")
        }
    }

    fun updateLatestCandle(candles: List<Candle>, price: Double, tf: Timeframe): List<Candle> {
        if (candles.isEmpty()) return candles
        val mutable = candles.toMutableList()
        val last = mutable.last()
        val prevVol = if (mutable.size >= 2) mutable[mutable.size - 2].volume else 10_000L
        val volAdd = ((prevVol * 0.04 + 1.0) * Random.nextDouble()).roundToLong().coerceAtLeast(1L)
        val updatedLast = last.copy(
            close = price,
            high = max(last.high, price),
            low = min(last.low, price),
            volume = last.volume + volAdd,
            tickCount = last.tickCount + 1
        )
        mutable[mutable.lastIndex] = updatedLast
        if (tf != Timeframe.D1 && updatedLast.tickCount >= 14) {
            var m = updatedLast.minuteOfDay + tf.stepMinutes
            var nd = false
            if (m >= 930) {
                m = 555
                nd = true
            }
            mutable.add(
                Candle(
                    open = price,
                    high = price,
                    low = price,
                    close = price,
                    volume = 100L,
                    index = updatedLast.index + 1,
                    minuteOfDay = m,
                    timeLabel = formatHm(m),
                    dateLabel = updatedLast.dateLabel,
                    isNewDay = nd,
                    tickCount = 0
                )
            )
            if (mutable.size > 220) mutable.removeAt(0)
        }
        return mutable
    }

    fun computeSectorHeatmap(stocks: List<StockItem>): List<SectorTile> {
        val bySymbol = stocks.associateBy { it.symbol }
        return sectorMap.map { (sector, syms) ->
            val avg = syms.mapNotNull { bySymbol[it]?.changePct }.average().takeIf { !it.isNaN() } ?: 0.0
            SectorTile(name = sector, avgChangePct = avg, symbols = syms)
        }
    }

    fun buildNiftyOptionsChain(spotPrice: Double): List<OptionStrikeRow> {
        val atm = ((spotPrice / 50.0).roundToInt()) * 50
        return (-3..3).map { offset ->
            val strike = atm + offset * 50
            val timeValue = 85.0 * exp(-abs(strike - spotPrice) / 130.0)
            val call = max(spotPrice - strike, 0.0) + timeValue
            val put = max(strike - spotPrice, 0.0) + timeValue
            OptionStrikeRow(
                strike = strike,
                callLtp = (call * 100.0).roundToLong() / 100.0,
                putLtp = (put * 100.0).roundToLong() / 100.0,
                isAtm = strike == atm
            )
        }
    }

    /** Returns true if current IST time is within NSE trading hours (Mon-Fri 09:15–15:30 IST). */
    fun isNseMarketOpenIst(nowMs: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(istZone).apply { timeInMillis = nowMs }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return false
        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return mins in 555..930 // 09:15 to 15:30 IST
    }

    /** Returns true if current IST time is past 3:15 PM (15:15 IST) on a weekday for intraday auto square-off. */
    fun isPastIntradaySquareOffIst(nowMs: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(istZone).apply { timeInMillis = nowMs }
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return false
        val mins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return mins >= 915 // 15:15 IST
    }

    fun currentIstTimeLabel(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("hh:mm a", Locale.US)
        fmt.timeZone = istZone
        return fmt.format(Date(nowMs))
    }

    fun currentWeekId(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(istZone).apply { timeInMillis = nowMs }
        val year = cal.get(Calendar.YEAR)
        val week = cal.get(Calendar.WEEK_OF_YEAR)
        return String.format(Locale.US, "%d-W%02d", year, week)
    }

    fun formatInr(amount: Double): String {
        val negative = amount < 0
        val absVal = abs(amount)
        val whole = absVal.toLong()
        val frac = ((absVal - whole) * 100.0).roundToInt().coerceIn(0, 99)
        val wholeStr = whole.toString()
        val formattedWhole = if (wholeStr.length <= 3) {
            wholeStr
        } else {
            val last3 = wholeStr.takeLast(3)
            val rest = wholeStr.dropLast(3)
            val grouped = rest.reversed().chunked(2).joinToString(",").reversed()
            "$grouped,$last3"
        }
        val sign = if (negative) "-" else ""
        return String.format(Locale.US, "%s₹%s.%02d", sign, formattedWhole, frac)
    }

    fun formatSignedInr(amount: Double): String =
        if (amount >= 0) "+${formatInr(amount)}" else formatInr(amount)

    fun formatVolume(vol: Long): String = when {
        vol >= 10_000_000L -> String.format(Locale.US, "%.2fCr", vol / 10_000_000.0)
        vol >= 100_000L -> String.format(Locale.US, "%.2fL", vol / 100_000.0)
        vol >= 1_000L -> String.format(Locale.US, "%.1fK", vol / 1_000.0)
        else -> vol.toString()
    }

    fun formatIndexValue(value: Double): String {
        val symbols = DecimalFormatSymbols(Locale.US)
        val fmt = DecimalFormat("#,##0.00", symbols)
        return fmt.format(value)
    }
}
