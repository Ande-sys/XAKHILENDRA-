package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.local.AccountCacheEntity
import com.example.data.local.AppDatabase
import com.example.domain.ChargesCalculator
import com.example.domain.SimulatorEngine
import com.example.firebase.FirebaseProvider
import com.example.model.ChartDrawing
import com.example.model.DataSourceMode
import com.example.model.DrawingTool
import com.example.model.LeaderboardEntry
import com.example.model.NamedWatchlist
import com.example.model.OrderSide
import com.example.model.OrderStatus
import com.example.model.OrderType
import com.example.model.Position
import com.example.model.PriceAlert
import com.example.model.ProductType
import com.example.model.TradeOrder
import com.example.ui.theme.ThemePreference
import com.google.firebase.Timestamp
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "TradingFirestoreRepo"

data class PersistedTradingState(
    val funds: Double = ChargesCalculator.STARTING_CAPITAL,
    val realisedPnl: Double = 0.0,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val dataSourceMode: DataSourceMode = DataSourceMode.SIMULATED,
    val leaderboardOptIn: Boolean = false,
    val blockedUserIds: Set<String> = emptySet(),
    val favorites: Set<String> = emptySet(),
    val watchlists: List<NamedWatchlist> = defaultWatchlists(),
    val positions: Map<String, Position> = emptyMap(),
    val orders: List<TradeOrder> = emptyList(),
    val alerts: List<PriceAlert> = emptyList(),
    val drawings: List<ChartDrawing> = emptyList()
) {
    companion object {
        fun defaultWatchlists(): List<NamedWatchlist> = listOf(
            NamedWatchlist("nifty_core", "Nifty Core", listOf("RELIANCE", "TCS", "HDFCBANK", "INFY", "ICICIBANK", "SBIN", "ITC", "LT")),
            NamedWatchlist("momentum", "High Beta", listOf("TATAMOTORS", "ADANIENT", "ZOMATO", "BAJFINANCE", "BHARTIARTL"))
        )
    }
}

class TradingFirestoreRepository(private val context: Context) {

    private val firestore get() = FirebaseProvider.firestore(context)
    private val cacheDao get() = AppDatabase.getInstance(context).accountCacheDao()

    suspend fun loadAccount(uid: String): PersistedTradingState {
        // 1. Try local Room cache first for instant load
        val localState = runCatching {
            cacheDao.getSnapshot(uid)?.payloadJson?.let { decodeFullJson(it) }
        }.getOrNull()

        // 2. Fetch authoritative cloud state from Firestore
        val cloudState = runCatching {
            val doc = firestore.collection("users").document(uid).get().await()
            if (!doc.exists()) return@runCatching null
            val ordersSnap = firestore.collection("users").document(uid)
                .collection("orders")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(120)
                .get()
                .await()

            val orders = ordersSnap.documents.mapNotNull { d ->
                val sym = d.getString("symbol") ?: return@mapNotNull null
                TradeOrder(
                    id = d.getString("orderId") ?: d.id,
                    symbol = sym,
                    side = runCatching { OrderSide.valueOf(d.getString("side") ?: "BUY") }.getOrDefault(OrderSide.BUY),
                    quantity = (d.getLong("quantity") ?: 1L).toInt(),
                    price = d.getDouble("price") ?: 0.0,
                    orderType = OrderType.entries.firstOrNull { it.label == d.getString("orderType") } ?: OrderType.MARKET,
                    productType = ProductType.entries.firstOrNull { it.label == d.getString("productType") } ?: ProductType.DELIVERY,
                    status = OrderStatus.entries.firstOrNull { it.label == d.getString("status") } ?: OrderStatus.EXECUTED,
                    charges = d.getDouble("charges") ?: 0.0,
                    realisedPnl = d.getDouble("realisedPnl") ?: 0.0,
                    reasonTag = d.getString("reasonTag").orEmpty(),
                    emotionTag = d.getString("emotionTag").orEmpty(),
                    note = d.getString("note").orEmpty(),
                    timeLabel = d.getString("timeLabel") ?: SimulatorEngine.currentIstTimeLabel(),
                    createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
            }

            PersistedTradingState(
                funds = doc.getDouble("funds") ?: ChargesCalculator.STARTING_CAPITAL,
                realisedPnl = doc.getDouble("realisedPnl") ?: 0.0,
                themePreference = runCatching { ThemePreference.valueOf(doc.getString("themeMode") ?: "SYSTEM") }
                    .getOrDefault(ThemePreference.SYSTEM),
                dataSourceMode = runCatching { DataSourceMode.valueOf(doc.getString("dataSourceMode") ?: "SIMULATED") }
                    .getOrDefault(DataSourceMode.SIMULATED),
                leaderboardOptIn = doc.getBoolean("leaderboardOptIn") ?: false,
                blockedUserIds = (doc.get("blockedUserIds") as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet(),
                favorites = (doc.get("favorites") as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet(),
                watchlists = decodeWatchlists(doc.getString("watchlistsJson").orEmpty()),
                positions = decodePositions(doc.getString("positionsJson").orEmpty()),
                orders = orders,
                alerts = decodeAlerts(doc.getString("alertsJson").orEmpty()),
                drawings = decodeDrawings(doc.getString("drawingsJson").orEmpty())
            )
        }.onFailure {
            Log.w(TAG, "Cloud load failed, falling back to local cache: ${it.message}")
        }.getOrNull()

        return cloudState ?: localState ?: PersistedTradingState()
    }

    suspend fun saveAccount(
        uid: String,
        displayName: String,
        email: String,
        state: PersistedTradingState
    ) {
        val encoded = encodeFullJson(state)
        runCatching {
            cacheDao.upsertSnapshot(AccountCacheEntity(uid, encoded, System.currentTimeMillis()))
        }
        runCatching {
            val payload = mapOf(
                "uid" to uid,
                "displayName" to displayName.ifBlank { "Trader" }.take(80),
                "avatarInitial" to (displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "X"),
                "email" to email,
                "funds" to state.funds.coerceAtLeast(0.0),
                "realisedPnl" to state.realisedPnl,
                "themeMode" to state.themePreference.name,
                "dataSourceMode" to state.dataSourceMode.name,
                "leaderboardOptIn" to state.leaderboardOptIn,
                "blockedUserIds" to state.blockedUserIds.toList(),
                "favorites" to state.favorites.toList(),
                "watchlistsJson" to encodeWatchlists(state.watchlists),
                "positionsJson" to encodePositions(state.positions),
                "alertsJson" to encodeAlerts(state.alerts),
                "drawingsJson" to encodeDrawings(state.drawings),
                "updatedAt" to Timestamp.now()
            )
            firestore.collection("users").document(uid).set(payload, SetOptions.merge()).await()
        }.onFailure {
            Log.w(TAG, "Account Firestore sync deferred: ${it.message}")
        }
    }

    suspend fun saveOrder(uid: String, order: TradeOrder) {
        runCatching {
            val payload = mapOf(
                "orderId" to order.id,
                "symbol" to order.symbol,
                "side" to order.side.label,
                "quantity" to order.quantity,
                "price" to order.price,
                "orderType" to order.orderType.label,
                "productType" to order.productType.label,
                "status" to order.status.label,
                "charges" to order.charges,
                "realisedPnl" to order.realisedPnl,
                "reasonTag" to order.reasonTag,
                "emotionTag" to order.emotionTag,
                "note" to order.note,
                "timeLabel" to order.timeLabel,
                "createdAt" to Timestamp(java.util.Date(order.createdAtMs.coerceAtMost(System.currentTimeMillis())))
            )
            firestore.collection("users").document(uid)
                .collection("orders").document(order.id)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure {
            Log.w(TAG, "Order Firestore sync deferred: ${it.message}")
        }
    }

    suspend fun updateLeaderboardEntry(
        uid: String,
        displayName: String,
        returnPct: Double,
        winRate: Double,
        totalTrades: Int,
        optIn: Boolean
    ) {
        runCatching {
            val docRef = firestore.collection("leaderboard").document(uid)
            if (!optIn) {
                docRef.delete().await()
                return
            }
            val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "X"
            val payload = mapOf(
                "uid" to uid,
                "displayName" to displayName.ifBlank { "Trader" }.take(80),
                "avatarInitial" to initial,
                "returnPct" to returnPct,
                "winRate" to winRate,
                "totalTrades" to totalTrades,
                "weekId" to SimulatorEngine.currentWeekId(),
                "updatedAt" to Timestamp.now()
            )
            docRef.set(payload, SetOptions.merge()).await()
        }.onFailure {
            Log.w(TAG, "Leaderboard update deferred: ${it.message}")
        }
    }

    fun observeLeaderboard(): Flow<List<LeaderboardEntry>> = callbackFlow {
        val reg = firestore.collection("leaderboard")
            .orderBy("returnPct", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Leaderboard listener error: ${err.message}")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { d ->
                    LeaderboardEntry(
                        uid = d.getString("uid") ?: d.id,
                        displayName = d.getString("displayName") ?: "Trader",
                        avatarInitial = d.getString("avatarInitial") ?: "X",
                        returnPct = d.getDouble("returnPct") ?: 0.0,
                        winRate = d.getDouble("winRate") ?: 0.0,
                        totalTrades = (d.getLong("totalTrades") ?: 0L).toInt(),
                        weekId = d.getString("weekId") ?: SimulatorEngine.currentWeekId(),
                        updatedAtMs = d.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                    )
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun exportAccountJson(state: PersistedTradingState): String = encodeFullJson(state)

    fun importAccountJson(rawJson: String): PersistedTradingState? = runCatching {
        decodeFullJson(rawJson)
    }.getOrNull()

    private fun encodeFullJson(state: PersistedTradingState): String {
        val root = JSONObject()
        root.put("funds", state.funds)
        root.put("realisedPnl", state.realisedPnl)
        root.put("themePreference", state.themePreference.name)
        root.put("dataSourceMode", state.dataSourceMode.name)
        root.put("leaderboardOptIn", state.leaderboardOptIn)
        root.put("favorites", JSONArray(state.favorites.toList()))
        root.put("blockedUserIds", JSONArray(state.blockedUserIds.toList()))
        root.put("watchlists", JSONArray(encodeWatchlists(state.watchlists)))
        root.put("positions", JSONArray(encodePositions(state.positions)))
        root.put("alerts", JSONArray(encodeAlerts(state.alerts)))
        root.put("drawings", JSONArray(encodeDrawings(state.drawings)))
        val ordArr = JSONArray()
        state.orders.take(120).forEach { o ->
            ordArr.put(JSONObject().apply {
                put("id", o.id)
                put("symbol", o.symbol)
                put("side", o.side.name)
                put("quantity", o.quantity)
                put("price", o.price)
                put("orderType", o.orderType.name)
                put("productType", o.productType.name)
                put("status", o.status.name)
                put("charges", o.charges)
                put("realisedPnl", o.realisedPnl)
                put("reasonTag", o.reasonTag)
                put("emotionTag", o.emotionTag)
                put("note", o.note)
                put("timeLabel", o.timeLabel)
                put("createdAtMs", o.createdAtMs)
            })
        }
        root.put("orders", ordArr)
        return root.toString(2)
    }

    private fun decodeFullJson(raw: String): PersistedTradingState {
        val root = JSONObject(raw)
        val favs = mutableSetOf<String>()
        root.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) favs.add(arr.getString(i))
        }
        val blocked = mutableSetOf<String>()
        root.optJSONArray("blockedUserIds")?.let { arr ->
            for (i in 0 until arr.length()) blocked.add(arr.getString(i))
        }
        val orders = mutableListOf<TradeOrder>()
        root.optJSONArray("orders")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                orders.add(
                    TradeOrder(
                        id = o.optString("id"),
                        symbol = o.optString("symbol"),
                        side = runCatching { OrderSide.valueOf(o.optString("side")) }.getOrDefault(OrderSide.BUY),
                        quantity = o.optInt("quantity", 1),
                        price = o.optDouble("price", 0.0),
                        orderType = runCatching { OrderType.valueOf(o.optString("orderType")) }.getOrDefault(OrderType.MARKET),
                        productType = runCatching { ProductType.valueOf(o.optString("productType")) }.getOrDefault(ProductType.DELIVERY),
                        status = runCatching { OrderStatus.valueOf(o.optString("status")) }.getOrDefault(OrderStatus.EXECUTED),
                        charges = o.optDouble("charges", 0.0),
                        realisedPnl = o.optDouble("realisedPnl", 0.0),
                        reasonTag = o.optString("reasonTag"),
                        emotionTag = o.optString("emotionTag"),
                        note = o.optString("note"),
                        timeLabel = o.optString("timeLabel"),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        }
        return PersistedTradingState(
            funds = root.optDouble("funds", ChargesCalculator.STARTING_CAPITAL).coerceAtLeast(0.0),
            realisedPnl = root.optDouble("realisedPnl", 0.0),
            themePreference = runCatching { ThemePreference.valueOf(root.optString("themePreference")) }.getOrDefault(ThemePreference.SYSTEM),
            dataSourceMode = runCatching { DataSourceMode.valueOf(root.optString("dataSourceMode")) }.getOrDefault(DataSourceMode.SIMULATED),
            leaderboardOptIn = root.optBoolean("leaderboardOptIn", false),
            blockedUserIds = blocked,
            favorites = favs,
            watchlists = decodeWatchlists(root.optJSONArray("watchlists")?.toString().orEmpty()),
            positions = decodePositions(root.optJSONArray("positions")?.toString().orEmpty()),
            orders = orders,
            alerts = decodeAlerts(root.optJSONArray("alerts")?.toString().orEmpty()),
            drawings = decodeDrawings(root.optJSONArray("drawings")?.toString().orEmpty())
        )
    }

    private fun encodeWatchlists(list: List<NamedWatchlist>): String = JSONArray().apply {
        list.forEach { w ->
            put(JSONObject().apply {
                put("id", w.id)
                put("name", w.name)
                put("symbols", JSONArray(w.symbols))
            })
        }
    }.toString()

    private fun decodeWatchlists(raw: String): List<NamedWatchlist> {
        if (raw.isBlank()) return PersistedTradingState.defaultWatchlists()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val symsArr = obj.optJSONArray("symbols") ?: JSONArray()
                val syms = (0 until symsArr.length()).map { symsArr.getString(it) }
                NamedWatchlist(obj.optString("id", "wl_$i"), obj.optString("name", "Watchlist"), syms)
            }.takeIf { it.isNotEmpty() } ?: PersistedTradingState.defaultWatchlists()
        }.getOrDefault(PersistedTradingState.defaultWatchlists())
    }

    private fun encodePositions(map: Map<String, Position>): String = JSONArray().apply {
        map.values.filter { it.quantity != 0 }.forEach { p ->
            put(JSONObject().apply {
                put("symbol", p.symbol)
                put("quantity", p.quantity)
                put("avgPrice", p.avgPrice)
                put("productType", p.productType.name)
                p.stopLoss?.let { put("stopLoss", it) }
                p.target?.let { put("target", it) }
                p.trailingOffset?.let { put("trailingOffset", it) }
                put("peakPrice", p.peakPrice)
            })
        }
    }.toString()

    private fun decodePositions(raw: String): Map<String, Position> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val out = LinkedHashMap<String, Position>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val sym = obj.optString("symbol")
                if (sym.isBlank()) continue
                val avg = obj.optDouble("avgPrice", 0.0)
                out[sym] = Position(
                    symbol = sym,
                    quantity = obj.optInt("quantity", 0),
                    avgPrice = avg,
                    productType = runCatching { ProductType.valueOf(obj.optString("productType")) }.getOrDefault(ProductType.DELIVERY),
                    stopLoss = if (obj.has("stopLoss")) obj.optDouble("stopLoss") else null,
                    target = if (obj.has("target")) obj.optDouble("target") else null,
                    trailingOffset = if (obj.has("trailingOffset")) obj.optDouble("trailingOffset") else null,
                    peakPrice = obj.optDouble("peakPrice", avg)
                )
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun encodeAlerts(list: List<PriceAlert>): String = JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().apply {
                put("id", a.id)
                put("symbol", a.symbol)
                put("targetPrice", a.targetPrice)
                put("triggerAbove", a.triggerAbove)
                put("createdAtMs", a.createdAtMs)
            })
        }
    }.toString()

    private fun decodeAlerts(raw: String): List<PriceAlert> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                PriceAlert(
                    id = obj.optString("id"),
                    symbol = obj.optString("symbol"),
                    targetPrice = obj.optDouble("targetPrice", 0.0),
                    triggerAbove = obj.optBoolean("triggerAbove", true),
                    createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeDrawings(list: List<ChartDrawing>): String = JSONArray().apply {
        list.forEach { d ->
            put(JSONObject().apply {
                put("id", d.id)
                put("symbol", d.symbol)
                put("tool", d.tool.name)
                put("priceStart", d.priceStart)
                put("priceEnd", d.priceEnd)
                put("indexStart", d.indexStart)
                put("indexEnd", d.indexEnd)
            })
        }
    }.toString()

    private fun decodeDrawings(raw: String): List<ChartDrawing> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                ChartDrawing(
                    id = obj.optString("id"),
                    symbol = obj.optString("symbol"),
                    tool = runCatching { DrawingTool.valueOf(obj.optString("tool")) }.getOrDefault(DrawingTool.HORIZONTAL_LINE),
                    priceStart = obj.optDouble("priceStart", 0.0),
                    priceEnd = obj.optDouble("priceEnd", 0.0),
                    indexStart = obj.optInt("indexStart", 0),
                    indexEnd = obj.optInt("indexEnd", 0)
                )
            }
        }.getOrDefault(emptyList())
    }
}
