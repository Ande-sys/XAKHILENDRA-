package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.PersistedTradingState
import com.example.data.firestore.TradingFirestoreRepository
import com.example.data.market.MarketDataRepository
import com.example.domain.ChargesCalculator
import com.example.domain.SimulatorEngine
import com.example.domain.TechnicalIndicators
import com.example.model.AiContextSnapshot
import com.example.model.AnalyticsSummary
import com.example.model.Candle
import com.example.model.ChartDrawing
import com.example.model.ChartType
import com.example.model.DataSourceMode
import com.example.model.DrawingTool
import com.example.model.IndexItem
import com.example.model.IpoItem
import com.example.model.LeaderboardEntry
import com.example.model.MarketNewsItem
import com.example.model.NamedWatchlist
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.OrderType
import com.example.model.Position
import com.example.model.PriceAlert
import com.example.model.ProductType
import com.example.model.ProviderStatus
import com.example.model.StockItem
import com.example.model.TechnicalSignalSummary
import com.example.model.Timeframe
import com.example.model.TradeOrder
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class WatchlistFilter(val label: String) {
    ALL("All"),
    FAVOURITES("★ Favourites"),
    GAINERS("Top Gainers"),
    LOSERS("Top Losers")
}

data class ChartConfig(
    val timeframe: Timeframe = Timeframe.M5,
    val chartType: ChartType = ChartType.CANDLE,
    val showMa20: Boolean = true,
    val showEma21: Boolean = false,
    val showBollinger: Boolean = false,
    val showRsi: Boolean = false,
    val showMacd: Boolean = false,
    val showVwap: Boolean = false,
    val showSupertrend: Boolean = false,
    val showVolumeProfile: Boolean = false,
    val activeDrawingTool: DrawingTool = DrawingTool.NONE,
    val visibleCount: Int = 60,
    val panOffset: Int = 0
)

data class TradingUiState(
    val stocks: List<StockItem> = SimulatorEngine.initialStocks(),
    val indices: List<IndexItem> = SimulatorEngine.initialIndices(),
    val ipos: List<IpoItem> = SimulatorEngine.demoIpos(),
    val news: List<MarketNewsItem> = SimulatorEngine.demoNews(),
    val funds: Double = ChargesCalculator.STARTING_CAPITAL,
    val positions: Map<String, Position> = emptyMap(),
    val orders: List<TradeOrder> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val watchlists: List<NamedWatchlist> = PersistedTradingState.defaultWatchlists(),
    val activeWatchlistId: String? = null, // null = All NSE stocks
    val watchlistFilter: WatchlistFilter = WatchlistFilter.ALL,
    val searchQuery: String = "",
    val selectedSymbol: String? = null,
    val chartConfig: ChartConfig = ChartConfig(),
    val activeCandles: List<Candle> = emptyList(),
    val activeSignal: TechnicalSignalSummary? = null,
    val drawings: List<ChartDrawing> = emptyList(),
    val alerts: List<PriceAlert> = emptyList(),
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val providerStatus: ProviderStatus = ProviderStatus(),
    val isOnline: Boolean = true,
    val isMarketOpenIst: Boolean = SimulatorEngine.isNseMarketOpenIst(),
    val enforceMarketHours: Boolean = false,
    val leaderboardOptIn: Boolean = false,
    val leaderboard: List<LeaderboardEntry> = emptyList(),
    val blockedUserIds: Set<String> = emptySet(),
    val toastMessage: String? = null
) {
    val selectedStock: StockItem?
        get() = selectedSymbol?.let { sym -> stocks.firstOrNull { it.symbol == sym } }

    val analytics: AnalyticsSummary
        get() = ChargesCalculator.computeAnalytics(orders, positions, stocks, funds)
}

class TradingViewModel(application: Application) : AndroidViewModel(application) {

    private val firestoreRepo = TradingFirestoreRepository(application.applicationContext)
    private val marketRepo = MarketDataRepository()

    private val _uiState = MutableStateFlow(TradingUiState())
    val uiState: StateFlow<TradingUiState> = _uiState.asStateFlow()

    private val candleStore = HashMap<String, List<Candle>>()

    private var boundUid: String? = null
    private var boundDisplayName: String = "Trader"
    private var boundEmail: String = ""
    private var leaderboardJob: Job? = null
    private var lastAutoSquareOffDay: Int = -1

    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _uiState.update { it.copy(isOnline = true) }
        }

        override fun onLost(network: Network) {
            _uiState.update { it.copy(isOnline = checkCurrentConnectivity()) }
        }
    }

    init {
        _uiState.update { it.copy(isOnline = checkCurrentConnectivity()) }
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }
        startMarketLoops()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
    }

    fun bindUser(uid: String, displayName: String, email: String) {
        if (boundUid == uid) return
        boundUid = uid
        boundDisplayName = displayName
        boundEmail = email

        viewModelScope.launch {
            val loaded = firestoreRepo.loadAccount(uid)
            _uiState.update { state ->
                state.copy(
                    funds = loaded.funds,
                    positions = loaded.positions,
                    orders = loaded.orders,
                    favorites = loaded.favorites,
                    watchlists = loaded.watchlists,
                    alerts = loaded.alerts,
                    drawings = loaded.drawings,
                    themePreference = loaded.themePreference,
                    leaderboardOptIn = loaded.leaderboardOptIn,
                    blockedUserIds = loaded.blockedUserIds,
                    providerStatus = state.providerStatus.copy(mode = loaded.dataSourceMode)
                )
            }
            if (loaded.dataSourceMode == DataSourceMode.LIVE_DELAYED) {
                refreshLiveMarketData()
            }
        }

        leaderboardJob?.cancel()
        leaderboardJob = viewModelScope.launch {
            firestoreRepo.observeLeaderboard().collect { entries ->
                _uiState.update { it.copy(leaderboard = entries) }
            }
        }
    }

    fun unbindUser() {
        boundUid = null
        leaderboardJob?.cancel()
        leaderboardJob = null
    }

    private fun startMarketLoops() {
        // 1. Fast 1.5s simulator tick loop + order fills + alerts + bracket/trailing SL + 3:15 PM IST auto square-off
        viewModelScope.launch {
            while (isActive) {
                delay(1500L)
                val current = _uiState.value
                val shouldSimulate = current.providerStatus.mode == DataSourceMode.SIMULATED ||
                    current.providerStatus.isFallbackActive

                if (shouldSimulate) {
                    val nextStocks = SimulatorEngine.tickStocks(current.stocks)
                    val nextIndices = SimulatorEngine.tickIndices(current.indices)
                    updateCandlesOnTick(nextStocks)
                    _uiState.update { st ->
                        val activeCandles = st.selectedSymbol?.let { sym ->
                            getOrBuildCandles(nextStocks.first { it.symbol == sym }, st.chartConfig.timeframe)
                        } ?: st.activeCandles
                        st.copy(
                            stocks = nextStocks,
                            indices = nextIndices,
                            activeCandles = activeCandles,
                            activeSignal = if (activeCandles.isNotEmpty()) TechnicalIndicators.computeSignal(activeCandles) else st.activeSignal,
                            isMarketOpenIst = SimulatorEngine.isNseMarketOpenIst()
                        )
                    }
                } else {
                    _uiState.update { it.copy(isMarketOpenIst = SimulatorEngine.isNseMarketOpenIst()) }
                }

                processPendingOrdersAndTriggers()
                checkPriceAlerts()
                checkIntradayAutoSquareOff()
            }
        }

        // 2. Live/Delayed Retrofit polling loop (12s interval with backoff handled inside MarketDataRepository)
        viewModelScope.launch {
            while (isActive) {
                delay(12_000L)
                if (_uiState.value.providerStatus.mode == DataSourceMode.LIVE_DELAYED) {
                    refreshLiveMarketData()
                }
            }
        }
    }

    private suspend fun refreshLiveMarketData() {
        val st = _uiState.value
        val prioritized = buildList {
            st.selectedSymbol?.let { add(it) }
            addAll(st.positions.keys)
            addAll(st.favorites)
            addAll(st.stocks.take(8).map { it.symbol })
        }.distinct()

        val (updatedStocks, status) = marketRepo.refreshStocksIfLive(
            mode = st.providerStatus.mode,
            currentStocks = st.stocks,
            symbolsToRefresh = prioritized
        )
        val updatedIndices = marketRepo.refreshIndicesIfLive(st.providerStatus.mode, st.indices)
        val updatedNews = marketRepo.fetchNews(st.providerStatus.mode)

        updateCandlesOnTick(updatedStocks)
        _uiState.update { curr ->
            val selCandles = curr.selectedSymbol?.let { sym ->
                val stock = updatedStocks.firstOrNull { it.symbol == sym }
                if (stock != null) getOrBuildCandles(stock, curr.chartConfig.timeframe) else curr.activeCandles
            } ?: curr.activeCandles
            curr.copy(
                stocks = updatedStocks,
                indices = updatedIndices,
                news = updatedNews,
                providerStatus = status,
                activeCandles = selCandles,
                activeSignal = if (selCandles.isNotEmpty()) TechnicalIndicators.computeSignal(selCandles) else curr.activeSignal
            )
        }
    }

    private fun updateCandlesOnTick(stocks: List<StockItem>) {
        val bySymbol = stocks.associateBy { it.symbol }
        val keys = candleStore.keys.toList()
        for (key in keys) {
            val parts = key.split("_")
            if (parts.size != 2) continue
            val sym = parts[0]
            val tf = Timeframe.entries.firstOrNull { it.label == parts[1] } ?: continue
            val stock = bySymbol[sym] ?: continue
            val existing = candleStore[key] ?: continue
            candleStore[key] = SimulatorEngine.updateLatestCandle(existing, stock.price, tf)
        }
    }

    private fun getOrBuildCandles(stock: StockItem, tf: Timeframe): List<Candle> {
        val key = "${stock.symbol}_${tf.label}"
        return candleStore.getOrPut(key) { SimulatorEngine.generateCandles(stock, tf) }
    }

    fun openStock(symbol: String) {
        val stock = _uiState.value.stocks.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) } ?: return
        val tf = _uiState.value.chartConfig.timeframe
        val candles = getOrBuildCandles(stock, tf)
        _uiState.update {
            it.copy(
                selectedSymbol = stock.symbol,
                activeCandles = candles,
                activeSignal = TechnicalIndicators.computeSignal(candles),
                chartConfig = it.chartConfig.copy(panOffset = 0)
            )
        }
        if (_uiState.value.providerStatus.mode == DataSourceMode.LIVE_DELAYED) {
            viewModelScope.launch {
                val liveCandles = marketRepo.fetchCandlesIfLive(DataSourceMode.LIVE_DELAYED, stock, tf)
                if (liveCandles != null) {
                    candleStore["${stock.symbol}_${tf.label}"] = liveCandles
                    _uiState.update { curr ->
                        if (curr.selectedSymbol == stock.symbol && curr.chartConfig.timeframe == tf) {
                            curr.copy(
                                activeCandles = liveCandles,
                                activeSignal = TechnicalIndicators.computeSignal(liveCandles)
                            )
                        } else curr
                    }
                }
            }
        }
    }

    fun closeStockDetail() {
        _uiState.update { it.copy(selectedSymbol = null) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setWatchlistFilter(filter: WatchlistFilter) {
        _uiState.update { it.copy(watchlistFilter = filter) }
    }

    fun selectNamedWatchlist(watchlistId: String?) {
        _uiState.update { it.copy(activeWatchlistId = watchlistId) }
    }

    fun createWatchlist(name: String, initialSymbols: List<String> = listOf("RELIANCE", "TCS", "INFY")) {
        val trimmed = name.trim().take(28)
        if (trimmed.isBlank()) return
        val newList = NamedWatchlist(
            id = "wl_${System.currentTimeMillis()}",
            name = trimmed,
            symbols = initialSymbols
        )
        _uiState.update { it.copy(watchlists = it.watchlists + newList, activeWatchlistId = newList.id) }
        showToast("Watchlist '$trimmed' created")
        persistAccountAsync()
    }

    fun toggleStockInWatchlist(watchlistId: String, symbol: String) {
        _uiState.update { st ->
            val updated = st.watchlists.map { wl ->
                if (wl.id != watchlistId) wl
                else if (symbol in wl.symbols) wl.copy(symbols = wl.symbols - symbol)
                else wl.copy(symbols = wl.symbols + symbol)
            }
            st.copy(watchlists = updated)
        }
        persistAccountAsync()
    }

    fun moveStockInWatchlist(watchlistId: String, symbol: String, moveUp: Boolean) {
        _uiState.update { st ->
            val updated = st.watchlists.map { wl ->
                if (wl.id != watchlistId) return@map wl
                val list = wl.symbols.toMutableList()
                val idx = list.indexOf(symbol)
                val target = if (moveUp) idx - 1 else idx + 1
                if (idx >= 0 && target in list.indices) {
                    val tmp = list[idx]
                    list[idx] = list[target]
                    list[target] = tmp
                }
                wl.copy(symbols = list)
            }
            st.copy(watchlists = updated)
        }
        persistAccountAsync()
    }

    fun toggleFavorite(symbol: String) {
        _uiState.update { st ->
            val next = if (symbol in st.favorites) st.favorites - symbol else st.favorites + symbol
            st.copy(favorites = next)
        }
        persistAccountAsync()
    }

    fun setTimeframe(tf: Timeframe) {
        val sym = _uiState.value.selectedSymbol ?: return
        val stock = _uiState.value.stocks.firstOrNull { it.symbol == sym } ?: return
        val candles = getOrBuildCandles(stock, tf)
        _uiState.update {
            it.copy(
                chartConfig = it.chartConfig.copy(timeframe = tf, panOffset = 0),
                activeCandles = candles,
                activeSignal = TechnicalIndicators.computeSignal(candles)
            )
        }
        if (_uiState.value.providerStatus.mode == DataSourceMode.LIVE_DELAYED) {
            viewModelScope.launch {
                marketRepo.fetchCandlesIfLive(DataSourceMode.LIVE_DELAYED, stock, tf)?.let { live ->
                    candleStore["${stock.symbol}_${tf.label}"] = live
                    _uiState.update { curr ->
                        if (curr.selectedSymbol == sym && curr.chartConfig.timeframe == tf) {
                            curr.copy(activeCandles = live, activeSignal = TechnicalIndicators.computeSignal(live))
                        } else curr
                    }
                }
            }
        }
    }

    fun updateChartConfig(transform: (ChartConfig) -> ChartConfig) {
        _uiState.update { st ->
            val next = transform(st.chartConfig)
            val maxPan = (st.activeCandles.size - next.visibleCount).coerceAtLeast(0)
            st.copy(
                chartConfig = next.copy(
                    visibleCount = next.visibleCount.coerceIn(20, 150),
                    panOffset = next.panOffset.coerceIn(0, maxPan)
                )
            )
        }
    }

    fun addChartDrawing(drawing: ChartDrawing) {
        _uiState.update { st -> st.copy(drawings = st.drawings + drawing) }
        showToast("${drawing.tool.label} added on ${drawing.symbol}")
        persistAccountAsync()
    }

    fun clearDrawingsForSymbol(symbol: String) {
        _uiState.update { st -> st.copy(drawings = st.drawings.filterNot { it.symbol == symbol }) }
        showToast("Cleared drawings on $symbol")
        persistAccountAsync()
    }

    fun setPriceAlert(symbol: String, targetPrice: Double) {
        val stock = _uiState.value.stocks.firstOrNull { it.symbol == symbol } ?: return
        if (targetPrice <= 0.0) {
            showToast("Enter a valid alert price")
            return
        }
        val alert = PriceAlert(
            id = UUID.randomUUID().toString(),
            symbol = symbol,
            targetPrice = targetPrice,
            triggerAbove = targetPrice >= stock.price
        )
        _uiState.update { it.copy(alerts = it.alerts + alert) }
        showToast("Alert set for $symbol at ${SimulatorEngine.formatInr(targetPrice)}")
        persistAccountAsync()
    }

    fun placeOrder(
        symbol: String,
        side: OrderSide,
        quantity: Int,
        orderType: OrderType,
        productType: ProductType,
        limitOrTriggerPrice: Double?,
        targetPrice: Double? = null,
        stopLossPrice: Double? = null,
        trailingOffset: Double? = null,
        reasonTag: String = "",
        emotionTag: String = "",
        note: String = ""
    ) {
        val st = _uiState.value
        val stock = st.stocks.firstOrNull { it.symbol == symbol } ?: return
        if (quantity <= 0) {
            showToast("Enter a quantity of 1 or more")
            return
        }
        if (st.enforceMarketHours && !SimulatorEngine.isNseMarketOpenIst()) {
            showToast("NSE market hours are 9:15 AM – 3:30 PM IST (disable market-hours guard in Settings to practice 24×7)")
            return
        }

        val effectivePrice = when (orderType) {
            OrderType.MARKET, OrderType.BRACKET, OrderType.TRAILING_SL ->
                ChargesCalculator.applySlippagePrice(side, stock.price, OrderType.MARKET)
            OrderType.LIMIT, OrderType.SL, OrderType.GTT ->
                limitOrTriggerPrice?.takeIf { it > 0.0 } ?: stock.price
        }

        val isPendingOrder = orderType in setOf(OrderType.LIMIT, OrderType.SL, OrderType.GTT)
        if (isPendingOrder) {
            val order = TradeOrder(
                id = "ORD_${System.currentTimeMillis()}",
                symbol = symbol,
                side = side,
                quantity = quantity,
                price = effectivePrice,
                triggerPrice = effectivePrice,
                targetPrice = targetPrice,
                stopLossPrice = stopLossPrice,
                trailingOffset = trailingOffset,
                orderType = orderType,
                productType = productType,
                status = OrderStatus.PENDING,
                reasonTag = reasonTag,
                emotionTag = emotionTag,
                note = note,
                timeLabel = SimulatorEngine.currentIstTimeLabel()
            )
            _uiState.update { it.copy(orders = listOf(order) + it.orders) }
            showToast("${orderType.label} ${side.label} placed at ${SimulatorEngine.formatInr(effectivePrice)}")
            persistOrderAndAccount(order)
            return
        }

        executeOrderNow(
            symbol = symbol,
            side = side,
            quantity = quantity,
            fillPrice = effectivePrice,
            orderType = orderType,
            productType = productType,
            targetPrice = targetPrice,
            stopLossPrice = stopLossPrice,
            trailingOffset = trailingOffset,
            reasonTag = reasonTag,
            emotionTag = emotionTag,
            note = note
        )
    }

    private fun executeOrderNow(
        symbol: String,
        side: OrderSide,
        quantity: Int,
        fillPrice: Double,
        orderType: OrderType,
        productType: ProductType,
        targetPrice: Double? = null,
        stopLossPrice: Double? = null,
        trailingOffset: Double? = null,
        reasonTag: String = "",
        emotionTag: String = "",
        note: String = "",
        existingPendingId: String? = null
    ) {
        val st = _uiState.value
        val charges = ChargesCalculator.estimate(side, quantity, fillPrice, orderType, productType)
        val totalCharges = charges.totalCharges
        val grossAmount = quantity * fillPrice
        val marginRequired = grossAmount * productType.marginMultiplier
        val existingPos = st.positions[symbol] ?: Position(symbol, 0, 0.0, productType)

        var newFunds = st.funds
        var realised = 0.0
        var newQty = existingPos.quantity
        var newAvg = existingPos.avgPrice

        if (side == OrderSide.BUY) {
            if (existingPos.quantity < 0) {
                // Covering short position
                val coverQty = min(quantity, abs(existingPos.quantity))
                val openLongQty = quantity - coverQty
                val coverPnl = (existingPos.avgPrice - fillPrice) * coverQty
                realised += coverPnl
                val releasedMargin = coverQty * existingPos.avgPrice * existingPos.productType.marginMultiplier
                val neededForNewLong = openLongQty * fillPrice * productType.marginMultiplier
                val delta = releasedMargin + coverPnl - neededForNewLong - totalCharges
                if (newFunds + delta < 0.0) {
                    rejectOrder(existingPendingId, symbol, side, quantity, fillPrice, orderType, productType, "Insufficient virtual funds")
                    return
                }
                newFunds += delta
                newQty = existingPos.quantity + quantity
                newAvg = if (newQty > 0) fillPrice else existingPos.avgPrice
            } else {
                val totalCost = marginRequired + totalCharges
                if (totalCost > newFunds) {
                    rejectOrder(existingPendingId, symbol, side, quantity, fillPrice, orderType, productType, "Insufficient virtual funds")
                    return
                }
                newFunds -= totalCost
                newQty = existingPos.quantity + quantity
                newAvg = ((existingPos.quantity * existingPos.avgPrice) + grossAmount) / newQty
            }
        } else {
            // SELL
            if (existingPos.quantity > 0) {
                val closeQty = min(quantity, existingPos.quantity)
                val openShortQty = quantity - closeQty
                val closePnl = (fillPrice - existingPos.avgPrice) * closeQty
                realised += closePnl
                val releasedCapital = closeQty * existingPos.avgPrice * existingPos.productType.marginMultiplier
                val neededShortMargin = openShortQty * fillPrice * productType.marginMultiplier
                val delta = releasedCapital + closePnl - neededShortMargin - totalCharges
                if (newFunds + delta < 0.0) {
                    rejectOrder(existingPendingId, symbol, side, quantity, fillPrice, orderType, productType, "Insufficient margin for short sell")
                    return
                }
                newFunds += delta
                newQty = existingPos.quantity - quantity
                newAvg = if (newQty < 0) fillPrice else existingPos.avgPrice
            } else {
                val totalMargin = marginRequired + totalCharges
                if (totalMargin > newFunds) {
                    rejectOrder(existingPendingId, symbol, side, quantity, fillPrice, orderType, productType, "Insufficient margin for short sell")
                    return
                }
                newFunds -= totalMargin
                val absOld = abs(existingPos.quantity)
                newQty = existingPos.quantity - quantity
                newAvg = ((absOld * existingPos.avgPrice) + grossAmount) / abs(newQty)
            }
        }

        val updatedPositions = st.positions.toMutableMap()
        if (newQty == 0) {
            updatedPositions.remove(symbol)
        } else {
            updatedPositions[symbol] = Position(
                symbol = symbol,
                quantity = newQty,
                avgPrice = newAvg,
                productType = productType,
                stopLoss = stopLossPrice ?: existingPos.stopLoss,
                target = targetPrice ?: existingPos.target,
                trailingOffset = trailingOffset ?: existingPos.trailingOffset,
                peakPrice = fillPrice
            )
        }

        val order = TradeOrder(
            id = existingPendingId ?: "ORD_${System.currentTimeMillis()}",
            symbol = symbol,
            side = side,
            quantity = quantity,
            price = fillPrice,
            targetPrice = targetPrice,
            stopLossPrice = stopLossPrice,
            trailingOffset = trailingOffset,
            orderType = orderType,
            productType = productType,
            status = OrderStatus.EXECUTED,
            charges = totalCharges,
            realisedPnl = realised,
            reasonTag = reasonTag,
            emotionTag = emotionTag,
            note = note,
            timeLabel = SimulatorEngine.currentIstTimeLabel()
        )

        val updatedOrders = if (existingPendingId != null) {
            st.orders.map { if (it.id == existingPendingId) order else it }
        } else {
            listOf(order) + st.orders
        }

        _uiState.update {
            it.copy(
                funds = newFunds.coerceAtLeast(0.0),
                positions = updatedPositions,
                orders = updatedOrders
            )
        }
        val verb = if (side == OrderSide.BUY) "Bought" else "Sold"
        showToast("$verb $quantity $symbol @ ${SimulatorEngine.formatInr(fillPrice)} (Charges ${SimulatorEngine.formatInr(totalCharges)})")
        persistOrderAndAccount(order)
    }

    private fun rejectOrder(
        existingPendingId: String?,
        symbol: String,
        side: OrderSide,
        quantity: Int,
        price: Double,
        orderType: OrderType,
        productType: ProductType,
        reason: String
    ) {
        if (existingPendingId != null) {
            _uiState.update { st ->
                st.copy(orders = st.orders.map {
                    if (it.id == existingPendingId) it.copy(status = OrderStatus.REJECTED, rejectReason = reason)
                    else it
                })
            }
        }
        showToast(reason)
    }

    fun cancelOrder(orderId: String) {
        _uiState.update { st ->
            st.copy(orders = st.orders.map {
                if (it.id == orderId && it.status == OrderStatus.PENDING) it.copy(status = OrderStatus.CANCELLED)
                else it
            })
        }
        showToast("Pending order cancelled")
        persistAccountAsync()
    }

    fun exitPosition(symbol: String, reasonNote: String = "Manual Exit") {
        val pos = _uiState.value.positions[symbol] ?: return
        if (pos.quantity == 0) return
        val stock = _uiState.value.stocks.firstOrNull { it.symbol == symbol } ?: return
        val exitSide = if (pos.quantity > 0) OrderSide.SELL else OrderSide.BUY
        executeOrderNow(
            symbol = symbol,
            side = exitSide,
            quantity = abs(pos.quantity),
            fillPrice = ChargesCalculator.applySlippagePrice(exitSide, stock.price, OrderType.MARKET),
            orderType = OrderType.MARKET,
            productType = pos.productType,
            note = reasonNote
        )
    }

    fun squareOffAllIntraday() {
        val intradayPositions = _uiState.value.positions.values.filter {
            it.productType == ProductType.INTRADAY && it.quantity != 0
        }
        if (intradayPositions.isEmpty()) {
            showToast("No open Intraday positions to square off")
            return
        }
        intradayPositions.forEach { pos ->
            exitPosition(pos.symbol, reasonNote = "Intraday Square-Off (3:15 PM IST)")
        }
        showToast("Squared off ${intradayPositions.size} intraday position(s)")
    }

    private fun processPendingOrdersAndTriggers() {
        val st = _uiState.value
        val stockMap = st.stocks.associateBy { it.symbol }

        // 1. Pending Limit / SL / GTT orders
        val pending = st.orders.filter { it.status == OrderStatus.PENDING }
        for (ord in pending) {
            val stock = stockMap[ord.symbol] ?: continue
            val trig = ord.triggerPrice ?: ord.price
            val hit = when (ord.orderType) {
                OrderType.LIMIT, OrderType.GTT ->
                    if (ord.side == OrderSide.BUY) stock.price <= trig else stock.price >= trig
                OrderType.SL ->
                    if (ord.side == OrderSide.BUY) stock.price >= trig else stock.price <= trig
                else -> false
            }
            if (hit) {
                executeOrderNow(
                    symbol = ord.symbol,
                    side = ord.side,
                    quantity = ord.quantity,
                    fillPrice = stock.price,
                    orderType = ord.orderType,
                    productType = ord.productType,
                    targetPrice = ord.targetPrice,
                    stopLossPrice = ord.stopLossPrice,
                    trailingOffset = ord.trailingOffset,
                    reasonTag = ord.reasonTag,
                    emotionTag = ord.emotionTag,
                    note = ord.note,
                    existingPendingId = ord.id
                )
            }
        }

        // 2. Bracket Target / SL & Trailing SL triggers on active positions
        val currentPositions = _uiState.value.positions.values.toList()
        for (pos in currentPositions) {
            if (pos.quantity == 0) continue
            val stock = stockMap[pos.symbol] ?: continue
            val isLong = pos.quantity > 0

            // Update trailing SL peak if applicable
            if (pos.trailingOffset != null && pos.trailingOffset > 0.0) {
                val updatedPeak = if (isLong) max(pos.peakPrice, stock.price) else min(pos.peakPrice, stock.price)
                val trailedStop = if (isLong) updatedPeak - pos.trailingOffset else updatedPeak + pos.trailingOffset
                if (updatedPeak != pos.peakPrice) {
                    _uiState.update { curr ->
                        val map = curr.positions.toMutableMap()
                        map[pos.symbol] = pos.copy(peakPrice = updatedPeak, stopLoss = trailedStop)
                        curr.copy(positions = map)
                    }
                }
                val hitTrail = if (isLong) stock.price <= trailedStop else stock.price >= trailedStop
                if (hitTrail) {
                    exitPosition(pos.symbol, reasonNote = "Trailing SL hit @ ${SimulatorEngine.formatInr(stock.price)}")
                    continue
                }
            }

            // Bracket Stop-Loss or Target hit
            val hitSl = pos.stopLoss?.let { sl -> if (isLong) stock.price <= sl else stock.price >= sl } ?: false
            val hitTgt = pos.target?.let { tgt -> if (isLong) stock.price >= tgt else stock.price <= tgt } ?: false
            if (hitSl) {
                exitPosition(pos.symbol, reasonNote = "Stop-Loss hit @ ${SimulatorEngine.formatInr(stock.price)}")
            } else if (hitTgt) {
                exitPosition(pos.symbol, reasonNote = "Target hit @ ${SimulatorEngine.formatInr(stock.price)}")
            }
        }
    }

    private fun checkPriceAlerts() {
        val st = _uiState.value
        if (st.alerts.isEmpty()) return
        val stockMap = st.stocks.associateBy { it.symbol }
        val remaining = mutableListOf<PriceAlert>()
        var triggeredMsg: String? = null
        for (a in st.alerts) {
            val stock = stockMap[a.symbol]
            if (stock == null) {
                remaining.add(a)
                continue
            }
            val hit = if (a.triggerAbove) stock.price >= a.targetPrice else stock.price <= a.targetPrice
            if (hit) {
                triggeredMsg = "Alert: ${a.symbol} reached ${SimulatorEngine.formatInr(a.targetPrice)}"
            } else {
                remaining.add(a)
            }
        }
        if (triggeredMsg != null) {
            _uiState.update { it.copy(alerts = remaining, toastMessage = triggeredMsg) }
            persistAccountAsync()
        }
    }

    private fun checkIntradayAutoSquareOff() {
        val today = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
            .get(java.util.Calendar.DAY_OF_YEAR)
        if (today != lastAutoSquareOffDay && SimulatorEngine.isPastIntradaySquareOffIst()) {
            val hasIntraday = _uiState.value.positions.values.any { it.productType == ProductType.INTRADAY && it.quantity != 0 }
            if (hasIntraday) {
                lastAutoSquareOffDay = today
                squareOffAllIntraday()
            }
        }
    }

    fun addVirtualFunds(amount: Double = 10_000.0) {
        _uiState.update { it.copy(funds = it.funds + amount) }
        showToast("${SimulatorEngine.formatInr(amount)} virtual funds added")
        persistAccountAsync()
    }

    fun withdrawVirtualFunds(amount: Double = 5_000.0) {
        if (_uiState.value.funds < amount) {
            showToast("Not enough available balance")
            return
        }
        _uiState.update { it.copy(funds = it.funds - amount) }
        showToast("${SimulatorEngine.formatInr(amount)} withdrawn")
        persistAccountAsync()
    }

    fun applyDemoIpo(index: Int) {
        val ipo = _uiState.value.ipos.getOrNull(index) ?: return
        _uiState.update { st ->
            st.copy(ipos = st.ipos.mapIndexed { i, item -> if (i == index) item.copy(applied = true) else item })
        }
        showToast("Demo IPO bid placed for ${ipo.name}")
    }

    fun updateOrderJournal(orderId: String, reasonTag: String, emotionTag: String, note: String) {
        val updatedOrder = _uiState.value.orders.firstOrNull { it.id == orderId }?.copy(
            reasonTag = reasonTag,
            emotionTag = emotionTag,
            note = note
        ) ?: return
        _uiState.update { st ->
            st.copy(orders = st.orders.map { if (it.id == orderId) updatedOrder else it })
        }
        showToast("Journal tags saved")
        persistOrderAndAccount(updatedOrder)
    }

    fun clearJournal() {
        _uiState.update { it.copy(orders = emptyList()) }
        showToast("Journal history cleared")
        persistAccountAsync()
    }

    fun toggleTheme() {
        _uiState.update { st ->
            val next = when (st.themePreference) {
                ThemePreference.SYSTEM -> ThemePreference.DARK
                ThemePreference.DARK -> ThemePreference.LIGHT
                ThemePreference.LIGHT -> ThemePreference.DARK
            }
            st.copy(themePreference = next)
        }
        persistAccountAsync()
    }

    fun setDataSourceMode(mode: DataSourceMode) {
        _uiState.update { st ->
            st.copy(
                providerStatus = st.providerStatus.copy(
                    mode = mode,
                    activeProvider = if (mode == DataSourceMode.SIMULATED) "Simulated" else "Connecting…",
                    isFallbackActive = false,
                    statusNote = if (mode == DataSourceMode.SIMULATED) "Simulated market · Virtual money only" else "Fetching delayed NSE quotes…"
                )
            )
        }
        persistAccountAsync()
        if (mode == DataSourceMode.LIVE_DELAYED) {
            viewModelScope.launch { refreshLiveMarketData() }
        }
    }

    fun setEnforceMarketHours(enabled: Boolean) {
        _uiState.update { it.copy(enforceMarketHours = enabled) }
    }

    fun setLeaderboardOptIn(optIn: Boolean) {
        _uiState.update { it.copy(leaderboardOptIn = optIn) }
        showToast(if (optIn) "Opted into weekly paper-trading leaderboard" else "Removed from leaderboard")
        persistAccountAsync()
        syncLeaderboardNow(optIn)
    }

    fun blockUser(userId: String) {
        _uiState.update { it.copy(blockedUserIds = it.blockedUserIds + userId) }
        showToast("User blocked")
        persistAccountAsync()
    }

    fun exportAccountJson(): String {
        val st = _uiState.value
        return firestoreRepo.exportAccountJson(toPersisted(st))
    }

    fun importAccountJson(raw: String): Boolean {
        val imported = firestoreRepo.importAccountJson(raw) ?: return false
        _uiState.update { st ->
            st.copy(
                funds = imported.funds,
                positions = imported.positions,
                orders = imported.orders,
                favorites = imported.favorites,
                watchlists = imported.watchlists,
                alerts = imported.alerts,
                drawings = imported.drawings,
                themePreference = imported.themePreference,
                leaderboardOptIn = imported.leaderboardOptIn
            )
        }
        showToast("Account backup imported successfully")
        persistAccountAsync()
        return true
    }

    fun buildAiContextSnapshot(): AiContextSnapshot {
        val st = _uiState.value
        val stock = st.selectedStock
        val candles = st.activeCandles.takeLast(8)
        val candleSummary = if (candles.isEmpty()) {
            "No chart open"
        } else {
            candles.joinToString("; ") { c ->
                "${c.timeLabel}: O=${"%.1f".format(c.open)} H=${"%.1f".format(c.high)} L=${"%.1f".format(c.low)} C=${"%.1f".format(c.close)}"
            }
        }
        val posSummary = if (st.positions.isEmpty()) {
            "No open positions"
        } else {
            st.positions.values.joinToString(", ") { p ->
                val ltp = st.stocks.firstOrNull { it.symbol == p.symbol }?.price ?: p.avgPrice
                val pnl = (ltp - p.avgPrice) * p.quantity
                "${p.symbol}: ${p.quantity} qty @ ₹${"%.1f".format(p.avgPrice)} (P&L ${SimulatorEngine.formatSignedInr(pnl)})"
            }
        }
        val lastTrade = st.orders.firstOrNull()?.let { o ->
            "${o.side.label} ${o.quantity} ${o.symbol} @ ₹${"%.2f".format(o.price)} (${o.orderType.label}/${o.productType.label}, Status=${o.status.label}, Realised P&L=${SimulatorEngine.formatSignedInr(o.realisedPnl)}, Reason=${o.reasonTag.ifBlank { "None" }})"
        } ?: "No practice trades recorded yet"

        return AiContextSnapshot(
            activeSymbol = stock?.symbol,
            activeStockName = stock?.name,
            activePrice = stock?.price,
            activeChangePct = stock?.changePct,
            timeframeLabel = st.chartConfig.timeframe.label,
            latestCandlesSummary = candleSummary,
            rsi14 = st.activeSignal?.rsi14,
            ma20 = st.activeSignal?.ma20,
            signalLabel = st.activeSignal?.label,
            virtualFunds = st.funds,
            portfolioSummary = posSummary,
            lastTradeSummary = lastTrade
        )
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun toPersisted(st: TradingUiState): PersistedTradingState = PersistedTradingState(
        funds = st.funds,
        realisedPnl = st.analytics.totalRealisedPnl,
        themePreference = st.themePreference,
        dataSourceMode = st.providerStatus.mode,
        leaderboardOptIn = st.leaderboardOptIn,
        blockedUserIds = st.blockedUserIds,
        favorites = st.favorites,
        watchlists = st.watchlists,
        positions = st.positions,
        orders = st.orders,
        alerts = st.alerts,
        drawings = st.drawings
    )

    private fun persistAccountAsync() {
        val uid = boundUid ?: return
        val snapshot = toPersisted(_uiState.value)
        viewModelScope.launch {
            firestoreRepo.saveAccount(uid, boundDisplayName, boundEmail, snapshot)
        }
    }

    private fun persistOrderAndAccount(order: TradeOrder) {
        val uid = boundUid ?: return
        val st = _uiState.value
        val snapshot = toPersisted(st)
        viewModelScope.launch {
            firestoreRepo.saveOrder(uid, order)
            firestoreRepo.saveAccount(uid, boundDisplayName, boundEmail, snapshot)
            if (st.leaderboardOptIn) {
                syncLeaderboardNow(true)
            }
        }
    }

    private fun syncLeaderboardNow(optIn: Boolean) {
        val uid = boundUid ?: return
        val st = _uiState.value
        val analytics = st.analytics
        val totalEquity = analytics.equityCurve.lastOrNull()?.equity ?: ChargesCalculator.STARTING_CAPITAL
        val returnPct = ((totalEquity - ChargesCalculator.STARTING_CAPITAL) / ChargesCalculator.STARTING_CAPITAL) * 100.0
        viewModelScope.launch {
            firestoreRepo.updateLeaderboardEntry(
                uid = uid,
                displayName = boundDisplayName,
                returnPct = returnPct,
                winRate = analytics.winRatePct,
                totalTrades = analytics.totalTrades,
                optIn = optIn
            )
        }
    }

    private fun checkCurrentConnectivity(): Boolean {
        val cm = connectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
