package com.example.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.TechnicalIndicators
import com.example.model.Candle
import com.example.model.ChartDrawing
import com.example.model.ChartType
import com.example.model.DrawingTool
import com.example.model.EquityPoint
import com.example.ui.theme.BrandPurpleSoft
import com.example.ui.theme.IndicatorBollinger
import com.example.ui.theme.IndicatorEma
import com.example.ui.theme.IndicatorMa
import com.example.ui.theme.IndicatorRsi
import com.example.ui.theme.IndicatorSupertrendDown
import com.example.ui.theme.IndicatorSupertrendUp
import com.example.ui.theme.IndicatorVwap
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.ChartConfig
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun TradingChartCanvas(
    symbol: String,
    candles: List<Candle>,
    prevClose: Double,
    config: ChartConfig,
    drawings: List<ChartDrawing>,
    onPanDelta: (Int) -> Unit,
    onSelectCandle: (Candle?) -> Unit,
    onAddDrawing: (ChartDrawing) -> Unit,
    modifier: Modifier = Modifier
) {
    val tc = LocalTradingColors.current
    var selectedLocalIdx by remember(symbol, config.timeframe) { mutableIntStateOf(-1) }
    var selectedY by remember(symbol, config.timeframe) { mutableFloatStateOf(0f) }
    var pendingAnchor by remember(symbol, config.activeDrawingTool) { mutableStateOf<Pair<Int, Double>?>(null) }

    val displaySeries = remember(candles, config.chartType) {
        if (config.chartType == ChartType.HEIKIN_ASHI) TechnicalIndicators.heikinAshi(candles) else candles
    }
    val sma20 = remember(candles, config.showMa20, config.showBollinger) {
        if (config.showMa20 || config.showBollinger) TechnicalIndicators.sma(candles, 20) else emptyList()
    }
    val ema21 = remember(candles, config.showEma21) {
        if (config.showEma21) TechnicalIndicators.ema(candles, 21) else emptyList()
    }
    val bb = remember(candles, config.showBollinger) {
        if (config.showBollinger) TechnicalIndicators.bollinger(candles, 20) else null
    }
    val rsiSeries = remember(candles, config.showRsi) {
        if (config.showRsi) TechnicalIndicators.rsi(candles, 14) else emptyList()
    }
    val macdSeries = remember(candles, config.showMacd) {
        if (config.showMacd) TechnicalIndicators.macd(candles) else null
    }
    val vwapSeries = remember(candles, config.showVwap) {
        if (config.showVwap) TechnicalIndicators.vwap(candles) else emptyList()
    }
    val supertrendSeries = remember(candles, config.showSupertrend) {
        if (config.showSupertrend) TechnicalIndicators.supertrend(candles) else emptyList()
    }

    val total = candles.size
    val vis = config.visibleCount.coerceIn(20, max(20, total))
    val offset = (total - vis - config.panOffset).coerceIn(0, (total - vis).coerceAtLeast(0))
    val visibleRaw = if (total > 0) candles.subList(offset, min(total, offset + vis)) else emptyList()
    val visibleDraw = if (total > 0) displaySeries.subList(offset, min(total, offset + vis)) else emptyList()
    val volProfile = remember(visibleRaw, config.showVolumeProfile) {
        if (config.showVolumeProfile) TechnicalIndicators.volumeProfile(visibleRaw, 12) else emptyList()
    }

    val textPaint = remember(tc.muted) {
        Paint().apply {
            isAntiAlias = true
            textSize = 26f
            color = tc.muted.toArgb()
        }
    }
    val badgeTextPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 26f
            color = android.graphics.Color.WHITE
            isFakeBoldText = true
        }
    }

    var dragAccum by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(340.dp)
            .testTag("trading_chart_canvas")
            .pointerInput(symbol, config.visibleCount, total) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f; selectedLocalIdx = -1; onSelectCandle(null) },
                    onHorizontalDrag = { _, dragAmount ->
                        dragAccum += dragAmount
                        val padPx = 150f
                        val candleW = ((size.width - padPx) / (vis + 3).coerceAtLeast(1)).coerceAtLeast(4f)
                        val stepCandles = (dragAccum / candleW).roundToInt()
                        if (stepCandles != 0) {
                            onPanDelta(stepCandles)
                            dragAccum -= stepCandles * candleW
                        }
                    }
                )
            }
            .pointerInput(symbol, config.activeDrawingTool, offset, visibleRaw) {
                detectTapGestures { tapOffset ->
                    if (visibleRaw.isEmpty()) return@detectTapGestures
                    val padPx = 150f
                    val candleW = (size.width - padPx) / (vis + 3).coerceAtLeast(1)
                    val localIdx = (tapOffset.x / candleW).toInt().coerceIn(0, visibleRaw.lastIndex)

                    val axisH = 44f
                    val volH = 84f
                    val rsiH = if (config.showRsi) 86f else 0f
                    val macdH = if (config.showMacd) 86f else 0f
                    val topPad = 16f
                    val bottomAxisY = size.height - axisH
                    val priceBottom = (bottomAxisY - volH - rsiH - macdH - 12f).coerceAtLeast(topPad + 60f)

                    var hi = visibleRaw.maxOf { it.high }
                    var lo = visibleRaw.minOf { it.low }
                    val range = (hi - lo).takeIf { it > 0.0 } ?: 1.0
                    hi += range * 0.06
                    lo -= range * 0.06
                    val tappedPrice = (hi - ((tapOffset.y - topPad) / (priceBottom - topPad)) * (hi - lo))
                        .coerceIn(lo, hi)

                    when (config.activeDrawingTool) {
                        DrawingTool.NONE -> {
                            selectedLocalIdx = localIdx
                            selectedY = tapOffset.y
                            onSelectCandle(visibleRaw[localIdx])
                        }
                        DrawingTool.HORIZONTAL_LINE -> {
                            onAddDrawing(
                                ChartDrawing(
                                    id = UUID.randomUUID().toString(),
                                    symbol = symbol,
                                    tool = DrawingTool.HORIZONTAL_LINE,
                                    priceStart = tappedPrice,
                                    priceEnd = tappedPrice,
                                    indexStart = offset + localIdx,
                                    indexEnd = offset + localIdx
                                )
                            )
                        }
                        DrawingTool.TRENDLINE, DrawingTool.FIBONACCI -> {
                            val anchor = pendingAnchor
                            if (anchor == null) {
                                pendingAnchor = (offset + localIdx) to tappedPrice
                            } else {
                                onAddDrawing(
                                    ChartDrawing(
                                        id = UUID.randomUUID().toString(),
                                        symbol = symbol,
                                        tool = config.activeDrawingTool,
                                        priceStart = anchor.second,
                                        priceEnd = tappedPrice,
                                        indexStart = anchor.first,
                                        indexEnd = offset + localIdx
                                    )
                                )
                                pendingAnchor = null
                            }
                        }
                    }
                }
            }
    ) {
        if (visibleRaw.isEmpty()) return@Canvas

        val w = size.width
        val h = size.height
        val padRight = 150f
        val plotW = (w - padRight).coerceAtLeast(100f)
        val axisH = 44f
        val volH = 74f
        val rsiH = if (config.showRsi) 82f else 0f
        val macdH = if (config.showMacd) 82f else 0f
        val topPad = 14f
        val bottomY = h - axisH
        val priceBottom = (bottomY - volH - rsiH - macdH - 10f).coerceAtLeast(topPad + 70f)

        val candleStep = plotW / (vis + 3)
        fun xOf(localIdx: Int): Float = (localIdx + 0.5f) * candleStep

        var hi = visibleRaw.maxOf { it.high }
        var lo = visibleRaw.minOf { it.low }
        val pr = (hi - lo).takeIf { it > 0.0 } ?: 1.0
        hi += pr * 0.06
        lo -= pr * 0.06
        fun yOf(price: Double): Float =
            (topPad + ((hi - price) / (hi - lo)) * (priceBottom - topPad)).toFloat()

        // 1. Horizontal price grid & right axis labels
        for (i in 0..4) {
            val v = lo + (hi - lo) * i / 4.0
            val y = yOf(v)
            drawLine(tc.line, Offset(0f, y), Offset(plotW, y), strokeWidth = 1.5f)
            drawContext.canvas.nativeCanvas.drawText(
                String.format(Locale.US, "%.1f", v),
                plotW + 10f,
                y + 9f,
                textPaint
            )
        }

        // 2. Vertical time grid & day separators
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
        visibleRaw.forEachIndexed { i, c ->
            val x = xOf(i)
            if (c.isNewDay) {
                drawLine(tc.muted.copy(alpha = 0.5f), Offset(x, topPad), Offset(x, bottomY), 1.5f, pathEffect = dash)
                drawContext.canvas.nativeCanvas.drawText(c.dateLabel, (x - 28f).coerceAtLeast(2f), bottomY + 30f, textPaint)
            } else if (i % 12 == 5) {
                drawLine(tc.line, Offset(x, topPad), Offset(x, bottomY), 1f)
                drawContext.canvas.nativeCanvas.drawText(c.timeLabel, (x - 24f).coerceAtLeast(2f), bottomY + 30f, textPaint)
            }
        }

        // 3. Optional Volume Profile horizontal bars
        if (config.showVolumeProfile && volProfile.isNotEmpty()) {
            val maxVp = volProfile.maxOf { it.volume }.coerceAtLeast(1L)
            val barH = ((priceBottom - topPad) / volProfile.size) * 0.72f
            volProfile.forEach { bucket ->
                val y = yOf(bucket.priceLevel)
                val barW = (bucket.volume.toFloat() / maxVp.toFloat()) * (plotW * 0.28f)
                drawRect(
                    color = BrandPurpleSoft.copy(alpha = 0.18f),
                    topLeft = Offset(0f, y - barH / 2f),
                    size = Size(barW, barH)
                )
            }
        }

        // 4. Volume histogram & Candles / Heikin Ashi
        val maxVol = visibleRaw.maxOf { it.volume }.coerceAtLeast(1L)
        val volBottom = bottomY - rsiH - macdH
        val isLineMode = config.chartType == ChartType.LINE || config.chartType == ChartType.AREA

        visibleDraw.forEachIndexed { i, c ->
            val x = xOf(i)
            val col = if (c.close >= c.open) tc.up else tc.down
            val vh = (c.volume.toFloat() / maxVol.toFloat()) * volH
            drawRect(
                color = col.copy(alpha = 0.32f),
                topLeft = Offset(x - candleStep * 0.35f, volBottom - vh),
                size = Size((candleStep * 0.7f).coerceAtLeast(2f), vh)
            )
            if (!isLineMode) {
                drawLine(col, Offset(x, yOf(c.high)), Offset(x, yOf(c.low)), strokeWidth = 2.2f)
                val bodyTop = yOf(max(c.open, c.close))
                val bodyBottom = yOf(min(c.open, c.close))
                drawRect(
                    color = col,
                    topLeft = Offset(x - candleStep * 0.35f, bodyTop),
                    size = Size((candleStep * 0.7f).coerceAtLeast(2.5f), max(2.5f, bodyBottom - bodyTop))
                )
            }
        }

        // 5. Line / Area mode
        if (isLineMode && visibleRaw.size >= 2) {
            val path = Path()
            visibleRaw.forEachIndexed { i, c ->
                val pt = Offset(xOf(i), yOf(c.close))
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(path, color = BrandPurpleSoft, style = Stroke(width = 4f, cap = StrokeCap.Round))
            if (config.chartType == ChartType.AREA) {
                val fillPath = Path().apply {
                    addPath(path)
                    lineTo(xOf(visibleRaw.lastIndex), priceBottom)
                    lineTo(xOf(0), priceBottom)
                    close()
                }
                drawPath(fillPath, color = BrandPurpleSoft.copy(alpha = 0.16f))
            }
        }

        // 6. Overlays: MA 20, EMA 21, Bollinger, VWAP, Supertrend
        if (config.showMa20 && sma20.isNotEmpty()) {
            drawOverlaySeries(visibleRaw.indices, { sma20.getOrNull(offset + it) }, ::xOf, ::yOf, IndicatorMa)
        }
        if (config.showEma21 && ema21.isNotEmpty()) {
            drawOverlaySeries(visibleRaw.indices, { ema21.getOrNull(offset + it) }, ::xOf, ::yOf, IndicatorEma)
        }
        if (config.showBollinger && bb != null) {
            drawOverlaySeries(visibleRaw.indices, { bb.upper.getOrNull(offset + it) }, ::xOf, ::yOf, IndicatorBollinger)
            drawOverlaySeries(visibleRaw.indices, { bb.lower.getOrNull(offset + it) }, ::xOf, ::yOf, IndicatorBollinger)
        }
        if (config.showVwap && vwapSeries.isNotEmpty()) {
            drawOverlaySeries(visibleRaw.indices, { vwapSeries.getOrNull(offset + it) }, ::xOf, ::yOf, IndicatorVwap)
        }
        if (config.showSupertrend && supertrendSeries.isNotEmpty()) {
            for (i in 1 until visibleRaw.size) {
                val prevPt = supertrendSeries.getOrNull(offset + i - 1) ?: continue
                val curPt = supertrendSeries.getOrNull(offset + i) ?: continue
                if (prevPt.isUpTrend == curPt.isUpTrend) {
                    val cColor = if (curPt.isUpTrend) IndicatorSupertrendUp else IndicatorSupertrendDown
                    drawLine(
                        color = cColor,
                        start = Offset(xOf(i - 1), yOf(prevPt.value).coerceIn(topPad, priceBottom)),
                        end = Offset(xOf(i), yOf(curPt.value).coerceIn(topPad, priceBottom)),
                        strokeWidth = 3f
                    )
                }
            }
        }

        // 7. User Drawing Tools (H-Line, Trendline, Fibonacci)
        val fibLevels = listOf(0.0, 0.236, 0.382, 0.5, 0.618, 1.0)
        drawings.filter { it.symbol == symbol }.forEach { d ->
            when (d.tool) {
                DrawingTool.HORIZONTAL_LINE -> {
                    val y = yOf(d.priceStart)
                    if (y in topPad..priceBottom) {
                        drawLine(IndicatorMa, Offset(0f, y), Offset(plotW, y), strokeWidth = 3f, pathEffect = dash)
                    }
                }
                DrawingTool.TRENDLINE -> {
                    val x1 = xOf(d.indexStart - offset)
                    val x2 = xOf(d.indexEnd - offset)
                    drawLine(
                        color = BrandPurpleSoft,
                        start = Offset(x1, yOf(d.priceStart)),
                        end = Offset(x2, yOf(d.priceEnd)),
                        strokeWidth = 3.5f
                    )
                }
                DrawingTool.FIBONACCI -> {
                    val span = d.priceEnd - d.priceStart
                    fibLevels.forEach { lvl ->
                        val p = d.priceStart + span * lvl
                        val y = yOf(p)
                        if (y in topPad..priceBottom) {
                            drawLine(IndicatorBollinger.copy(alpha = 0.7f), Offset(0f, y), Offset(plotW, y), strokeWidth = 2f)
                            drawContext.canvas.nativeCanvas.drawText(
                                "${(lvl * 100).roundToInt()}% (${String.format(Locale.US, "%.1f", p)})",
                                8f,
                                y - 5f,
                                textPaint
                            )
                        }
                    }
                }
                DrawingTool.NONE -> Unit
            }
        }

        // 8. Previous close dotted line & Current LTP dashed line + right pill
        if (prevClose in lo..hi) {
            val py = yOf(prevClose)
            drawLine(tc.muted.copy(alpha = 0.6f), Offset(0f, py), Offset(plotW, py), 2f, pathEffect = dash)
        }
        val latest = visibleRaw.last()
        val lastY = yOf(latest.close)
        val lastCol = if (latest.close >= latest.open) tc.up else tc.down
        drawLine(lastCol, Offset(0f, lastY), Offset(plotW, lastY), 2.5f, pathEffect = dash)
        drawRect(lastCol, topLeft = Offset(plotW, lastY - 18f), size = Size(padRight, 36f))
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "%.2f", latest.close),
            plotW + 8f,
            lastY + 9f,
            badgeTextPaint
        )

        // 9. RSI 14 sub-pane
        if (config.showRsi && rsiSeries.isNotEmpty()) {
            val rTop = bottomY - rsiH - macdH + 6f
            val rBot = rTop + rsiH - 12f
            fun rY(v: Double): Float = (rBot - (v / 100.0) * (rBot - rTop)).toFloat()
            drawLine(tc.line, Offset(0f, rY(70.0)), Offset(plotW, rY(70.0)), 1.5f)
            drawLine(tc.line, Offset(0f, rY(30.0)), Offset(plotW, rY(30.0)), 1.5f)
            val rsiPath = Path()
            var started = false
            for (i in visibleRaw.indices) {
                val rv = rsiSeries.getOrNull(offset + i) ?: continue
                val pt = Offset(xOf(i), rY(rv))
                if (!started) {
                    rsiPath.moveTo(pt.x, pt.y)
                    started = true
                } else rsiPath.lineTo(pt.x, pt.y)
            }
            if (started) drawPath(rsiPath, IndicatorRsi, style = Stroke(width = 3f))
            drawContext.canvas.nativeCanvas.drawText("RSI 14", 8f, rTop + 20f, textPaint)
        }

        // 10. MACD sub-pane
        if (config.showMacd && macdSeries != null) {
            val mTop = bottomY - macdH + 6f
            val mBot = bottomY - 6f
            val visVals = visibleRaw.indices.mapNotNull { macdSeries.macd.getOrNull(offset + it) }
            val maxAbs = visVals.maxOfOrNull { abs(it) }?.takeIf { it > 0.001 } ?: 1.0
            val midY = (mTop + mBot) / 2f
            fun mY(v: Double): Float = (midY - (v / maxAbs) * ((mBot - mTop) / 2f)).toFloat()
            drawLine(tc.line, Offset(0f, midY), Offset(plotW, midY), 1.2f)
            for (i in visibleRaw.indices) {
                val hist = macdSeries.histogram.getOrNull(offset + i) ?: continue
                val hy = mY(hist)
                drawLine(
                    color = if (hist >= 0) tc.up.copy(alpha = 0.6f) else tc.down.copy(alpha = 0.6f),
                    start = Offset(xOf(i), midY),
                    end = Offset(xOf(i), hy),
                    strokeWidth = (candleStep * 0.45f).coerceAtLeast(2f)
                )
            }
            drawOverlaySeries(visibleRaw.indices, { macdSeries.macd.getOrNull(offset + it) }, ::xOf, ::mY, IndicatorBollinger)
            drawOverlaySeries(visibleRaw.indices, { macdSeries.signal.getOrNull(offset + it) }, ::xOf, ::mY, IndicatorMa)
            drawContext.canvas.nativeCanvas.drawText("MACD", 8f, mTop + 20f, textPaint)
        }

        // 11. Crosshair Inspector
        if (selectedLocalIdx in visibleRaw.indices) {
            val sx = xOf(selectedLocalIdx)
            val sy = selectedY.coerceIn(topPad, priceBottom)
            drawLine(tc.muted, Offset(sx, topPad), Offset(sx, bottomY), 2f, pathEffect = dash)
            drawLine(tc.muted, Offset(0f, sy), Offset(plotW, sy), 2f, pathEffect = dash)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOverlaySeries(
    indices: IntRange,
    valueAt: (Int) -> Double?,
    xOf: (Int) -> Float,
    yOf: (Double) -> Float,
    color: Color
) {
    val path = Path()
    var started = false
    for (i in indices) {
        val v = valueAt(i) ?: continue
        val pt = Offset(xOf(i), yOf(v))
        if (!started) {
            path.moveTo(pt.x, pt.y)
            started = true
        } else path.lineTo(pt.x, pt.y)
    }
    if (started) drawPath(path, color = color, style = Stroke(width = 2.8f, cap = StrokeCap.Round))
}

@Composable
fun MiniSparklineCanvas(
    points: List<Double>,
    isUp: Boolean,
    modifier: Modifier = Modifier
) {
    val tc = LocalTradingColors.current
    val strokeColor = if (isUp) tc.up else tc.down
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minP = points.min()
        val maxP = points.max()
        val span = (maxP - minP).takeIf { it > 0.0 } ?: 1.0
        val stepX = size.width / (points.size - 1)
        val path = Path()
        points.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - (((v - minP) / span) * size.height).toFloat()
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = strokeColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
}

@Composable
fun EquityCurveCanvas(
    points: List<EquityPoint>,
    modifier: Modifier = Modifier
) {
    val tc = LocalTradingColors.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
    ) {
        if (points.size < 2) return@Canvas
        val minE = points.minOf { it.equity }
        val maxE = points.maxOf { it.equity }
        val span = (maxE - minE).takeIf { it > 1.0 } ?: 1000.0
        val stepX = size.width / (points.size - 1)
        val isPositive = points.last().equity >= points.first().equity
        val lineCol = if (isPositive) tc.up else tc.down

        val path = Path()
        points.forEachIndexed { i, pt ->
            val x = i * stepX
            val y = size.height - 12f - (((pt.equity - minE) / span) * (size.height - 24f)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineCol, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
        val fillPath = Path().apply {
            addPath(path)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fillPath, color = lineCol.copy(alpha = 0.14f))
    }
}
