package com.example.domain

import com.example.model.Candle
import com.example.model.TechnicalSignalSummary
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class BollingerBands(
    val middle: List<Double?>,
    val upper: List<Double?>,
    val lower: List<Double?>
)

data class MacdSeries(
    val macd: List<Double?>,
    val signal: List<Double?>,
    val histogram: List<Double?>
)

data class SupertrendPoint(
    val value: Double,
    val isUpTrend: Boolean
)

data class VolumeBucket(
    val priceLevel: Double,
    val volume: Long
)

object TechnicalIndicators {

    fun heikinAshi(candles: List<Candle>): List<Candle> {
        if (candles.isEmpty()) return emptyList()
        val result = ArrayList<Candle>(candles.size)
        var prevOpen = 0.0
        var prevClose = 0.0
        candles.forEachIndexed { i, c ->
            val haClose = (c.open + c.high + c.low + c.close) / 4.0
            val haOpen = if (i == 0) (c.open + c.close) / 2.0 else (prevOpen + prevClose) / 2.0
            val haHigh = max(c.high, max(haOpen, haClose))
            val haLow = min(c.low, min(haOpen, haClose))
            prevOpen = haOpen
            prevClose = haClose
            result.add(c.copy(open = haOpen, high = haHigh, low = haLow, close = haClose))
        }
        return result
    }

    fun sma(candles: List<Candle>, period: Int = 20): List<Double?> {
        if (candles.isEmpty()) return emptyList()
        val out = ArrayList<Double?>(candles.size)
        var sum = 0.0
        for (i in candles.indices) {
            sum += candles[i].close
            if (i >= period) sum -= candles[i - period].close
            out.add(if (i >= period - 1) sum / period else null)
        }
        return out
    }

    fun emaValues(values: List<Double>, period: Int = 21): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1.0)
        var e = values.first()
        return values.map { v ->
            e = v * k + e * (1.0 - k)
            e
        }
    }

    fun ema(candles: List<Candle>, period: Int = 21): List<Double> =
        emaValues(candles.map { it.close }, period)

    fun bollinger(candles: List<Candle>, period: Int = 20, stdMult: Double = 2.0): BollingerBands {
        val mid = sma(candles, period)
        val up = ArrayList<Double?>(candles.size)
        val lo = ArrayList<Double?>(candles.size)
        for (i in candles.indices) {
            val m = mid[i]
            if (m == null) {
                up.add(null)
                lo.add(null)
            } else {
                var variance = 0.0
                for (z in (i - period + 1)..i) {
                    val diff = candles[z].close - m
                    variance += diff * diff
                }
                val sd = sqrt(variance / period)
                up.add(m + stdMult * sd)
                lo.add(m - stdMult * sd)
            }
        }
        return BollingerBands(mid, up, lo)
    }

    fun rsi(candles: List<Candle>, period: Int = 14): List<Double?> {
        if (candles.isEmpty()) return emptyList()
        val out = ArrayList<Double?>(candles.size)
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in candles.indices) {
            if (i == 0) {
                out.add(null)
                continue
            }
            val diff = candles[i].close - candles[i - 1].close
            val gain = max(diff, 0.0)
            val loss = max(-diff, 0.0)
            if (i <= period) {
                avgGain += gain / period
                avgLoss += loss / period
                if (i < period) {
                    out.add(null)
                } else {
                    val rs = avgGain / (if (avgLoss == 0.0) 1e-9 else avgLoss)
                    out.add(100.0 - 100.0 / (1.0 + rs))
                }
            } else {
                avgGain = (avgGain * (period - 1) + gain) / period
                avgLoss = (avgLoss * (period - 1) + loss) / period
                val rs = avgGain / (if (avgLoss == 0.0) 1e-9 else avgLoss)
                out.add(100.0 - 100.0 / (1.0 + rs))
            }
        }
        return out
    }

    fun macd(candles: List<Candle>, fast: Int = 12, slow: Int = 26, signalPeriod: Int = 9): MacdSeries {
        if (candles.isEmpty()) return MacdSeries(emptyList(), emptyList(), emptyList())
        val closes = candles.map { it.close }
        val fastEma = emaValues(closes, fast)
        val slowEma = emaValues(closes, slow)
        val macdRaw = closes.indices.map { i -> fastEma[i] - slowEma[i] }
        val sigRaw = emaValues(macdRaw, signalPeriod)
        val macdList = macdRaw.mapIndexed { i, v -> if (i < slow) null else v }
        val sigList = sigRaw.mapIndexed { i, v -> if (i < slow) null else v }
        val histList = macdRaw.indices.map { i -> if (i < slow) null else macdRaw[i] - sigRaw[i] }
        return MacdSeries(macdList, sigList, histList)
    }

    fun vwap(candles: List<Candle>): List<Double> {
        var cumPv = 0.0
        var cumVol = 0.0
        return candles.map { c ->
            if (c.isNewDay) {
                cumPv = 0.0
                cumVol = 0.0
            }
            val typical = (c.high + c.low + c.close) / 3.0
            cumPv += typical * c.volume
            cumVol += c.volume
            if (cumVol > 0.0) cumPv / cumVol else typical
        }
    }

    fun supertrend(candles: List<Candle>, period: Int = 10, multiplier: Double = 3.0): List<SupertrendPoint> {
        if (candles.isEmpty()) return emptyList()
        val tr = DoubleArray(candles.size)
        for (i in candles.indices) {
            val c = candles[i]
            tr[i] = if (i == 0) {
                c.high - c.low
            } else {
                val pc = candles[i - 1].close
                max(c.high - c.low, max(abs(c.high - pc), abs(c.low - pc)))
            }
        }
        val atr = DoubleArray(candles.size)
        var sum = 0.0
        for (i in candles.indices) {
            sum += tr[i]
            if (i >= period) sum -= tr[i - period]
            atr[i] = sum / min(i + 1, period)
        }
        val out = ArrayList<SupertrendPoint>(candles.size)
        var finalUpper = 0.0
        var finalLower = 0.0
        var upTrend = true

        for (i in candles.indices) {
            val c = candles[i]
            val hl2 = (c.high + c.low) / 2.0
            val basicUpper = hl2 + multiplier * atr[i]
            val basicLower = hl2 - multiplier * atr[i]
            if (i == 0) {
                finalUpper = basicUpper
                finalLower = basicLower
                upTrend = true
            } else {
                val prevClose = candles[i - 1].close
                finalUpper = if (basicUpper < finalUpper || prevClose > finalUpper) basicUpper else finalUpper
                finalLower = if (basicLower > finalLower || prevClose < finalLower) basicLower else finalLower
                upTrend = when {
                    upTrend && c.close < finalLower -> false
                    !upTrend && c.close > finalUpper -> true
                    else -> upTrend
                }
            }
            out.add(SupertrendPoint(value = if (upTrend) finalLower else finalUpper, isUpTrend = upTrend))
        }
        return out
    }

    fun volumeProfile(candles: List<Candle>, buckets: Int = 14): List<VolumeBucket> {
        if (candles.isEmpty() || buckets <= 0) return emptyList()
        val hi = candles.maxOf { it.high }
        val lo = candles.minOf { it.low }
        val span = (hi - lo).takeIf { it > 0.0 } ?: 1.0
        val sums = LongArray(buckets)
        for (c in candles) {
            val mid = (c.high + c.low + c.close) / 3.0
            val idx = (((mid - lo) / span) * (buckets - 1)).toInt().coerceIn(0, buckets - 1)
            sums[idx] += c.volume
        }
        return (0 until buckets).map { idx ->
            val level = lo + (idx + 0.5) * (span / buckets)
            VolumeBucket(priceLevel = level, volume = sums[idx])
        }
    }

    fun computeSignal(candles: List<Candle>): TechnicalSignalSummary {
        if (candles.size < 21) {
            val price = candles.lastOrNull()?.close ?: 0.0
            return TechnicalSignalSummary("Neutral", null, 50.0, price, price, 0.0, 0.0, price, true, true)
        }
        val rsiVal = rsi(candles).lastOrNull() ?: 50.0
        val ma20 = sma(candles, 20).lastOrNull() ?: candles.last().close
        val ema21 = ema(candles, 21).lastOrNull() ?: candles.last().close
        val macdRes = macd(candles)
        val macdLine = macdRes.macd.lastOrNull() ?: 0.0
        val macdSig = macdRes.signal.lastOrNull() ?: 0.0
        val vwapVal = vwap(candles).lastOrNull() ?: candles.last().close
        val stUp = supertrend(candles).lastOrNull()?.isUpTrend ?: true
        val price = candles.last().close
        val prev5 = candles[max(0, candles.size - 6)].close

        val score = (if (price > ma20) 1 else -1) +
            (if (rsiVal < 35.0) 1 else if (rsiVal > 65.0) -1 else 0) +
            (if (price > prev5) 1 else -1) +
            (if (macdLine > macdSig) 1 else -1)

        val (label, bullish) = when {
            score >= 3 -> "Strong Buy" to true
            score >= 1 -> "Buy" to true
            score == 0 -> "Neutral" to null
            score <= -3 -> "Strong Sell" to false
            else -> "Sell" to false
        }

        return TechnicalSignalSummary(
            label = label,
            isBullish = bullish,
            rsi14 = rsiVal,
            ma20 = ma20,
            ema21 = ema21,
            macdLine = macdLine,
            macdSignal = macdSig,
            vwap = vwapVal,
            supertrendUp = stUp,
            aboveMa20 = price > ma20
        )
    }
}
