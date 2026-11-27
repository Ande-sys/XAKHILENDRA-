package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SimulatorEngine
import com.example.model.StockItem
import com.example.ui.components.MiniSparklineCanvas
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.TradingUiState
import com.example.viewmodel.WatchlistFilter
import java.util.Locale

@Composable
fun WatchlistScreen(
    state: TradingUiState,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (WatchlistFilter) -> Unit,
    onSelectWatchlist: (String?) -> Unit,
    onCreateWatchlist: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onMoveStock: (String, String, Boolean) -> Unit,
    onOpenStock: (String) -> Unit
) {
    val tc = LocalTradingColors.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }

    val activeWatchlist = state.activeWatchlistId?.let { id ->
        state.watchlists.firstOrNull { it.id == id }
    }

    val filteredStocks = remember(
        state.stocks,
        state.searchQuery,
        state.watchlistFilter,
        state.favorites,
        activeWatchlist
    ) {
        val base = if (activeWatchlist != null) {
            val map = state.stocks.associateBy { it.symbol }
            activeWatchlist.symbols.mapNotNull { map[it] }
        } else {
            state.stocks
        }
        val searched = if (state.searchQuery.isBlank()) base else {
            val q = state.searchQuery.trim().lowercase(Locale.US)
            base.filter {
                it.symbol.lowercase(Locale.US).contains(q) ||
                    it.name.lowercase(Locale.US).contains(q) ||
                    it.sector.lowercase(Locale.US).contains(q)
            }
        }
        when (state.watchlistFilter) {
            WatchlistFilter.ALL -> searched
            WatchlistFilter.FAVOURITES -> searched.filter { it.symbol in state.favorites }
            WatchlistFilter.GAINERS -> searched.sortedByDescending { it.changePct }
            WatchlistFilter.LOSERS -> searched.sortedBy { it.changePct }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search stocks, e.g. TCS, RELIANCE", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("watchlist_search_input")
            )
        }

        // Named watchlists row
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                item {
                    FilterChip(
                        selected = state.activeWatchlistId == null,
                        onClick = { onSelectWatchlist(null) },
                        label = { Text("All NSE (${state.stocks.size})", fontSize = 12.sp) }
                    )
                }
                items(state.watchlists, key = { it.id }) { wl ->
                    FilterChip(
                        selected = state.activeWatchlistId == wl.id,
                        onClick = { onSelectWatchlist(wl.id) },
                        label = { Text("${wl.name} (${wl.symbols.size})", fontSize = 12.sp) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { showCreateDialog = true },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("New list", fontSize = 12.sp) }
                    )
                }
            }
        }

        // Filter row (All, Favourites, Top Gainers, Top Losers)
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) {
                items(WatchlistFilter.entries) { f ->
                    FilterChip(
                        selected = state.watchlistFilter == f,
                        onClick = { onFilterSelect(f) },
                        label = { Text(f.label, fontSize = 12.sp) }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${activeWatchlist?.name ?: "My Watchlist"} (${filteredStocks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = tc.muted
                )
                if (state.providerStatus.isFallbackActive) {
                    Surface(
                        color = WarningAmber.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "Using simulated data",
                            color = WarningAmber,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        if (filteredStocks.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No stock matches your filter. Try another name or add favourites.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tc.muted
                    )
                }
            }
        } else {
            items(filteredStocks, key = { it.symbol }) { stock ->
                StockWatchlistRow(
                    stock = stock,
                    isFav = stock.symbol in state.favorites,
                    showReorder = activeWatchlist != null && state.watchlistFilter == WatchlistFilter.ALL,
                    onToggleFav = { onToggleFavorite(stock.symbol) },
                    onMoveUp = { activeWatchlist?.let { onMoveStock(it.id, stock.symbol, true) } },
                    onMoveDown = { activeWatchlist?.let { onMoveStock(it.id, stock.symbol, false) } },
                    onClick = { onOpenStock(stock.symbol) }
                )
                HorizontalDivider(color = tc.line, thickness = 0.8.dp)
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Watchlist") },
            text = {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text("Watchlist name") },
                    placeholder = { Text("e.g. Swing Ideas") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newListName.isNotBlank()) {
                        onCreateWatchlist(newListName)
                        newListName = ""
                        showCreateDialog = false
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StockWatchlistRow(
    stock: StockItem,
    isFav: Boolean,
    showReorder: Boolean,
    onToggleFav: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onClick: () -> Unit
) {
    val tc = LocalTradingColors.current
    val deltaColor = if (stock.isUp) tc.up else tc.down

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(tc.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag("stock_row_${stock.symbol}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onToggleFav,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = "Toggle favourite for ${stock.symbol}",
                tint = if (isFav) WarningAmber else tc.muted
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stock.symbol,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = tc.bg,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = stock.sector,
                        style = MaterialTheme.typography.labelSmall,
                        color = tc.muted,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = "NSE · ${stock.name}",
                style = MaterialTheme.typography.bodySmall,
                color = tc.muted,
                maxLines = 1
            )
        }

        MiniSparklineCanvas(
            points = stock.sparkline,
            isUp = stock.isUp,
            modifier = Modifier
                .width(52.dp)
                .height(24.dp)
                .padding(horizontal = 4.dp)
        )

        Spacer(modifier = Modifier.width(6.dp))

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = SimulatorEngine.formatInr(stock.price),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = deltaColor
            )
            Text(
                text = String.format(
                    Locale.US,
                    "%+.2f (%+.2f%%)",
                    stock.change,
                    stock.changePct
                ),
                style = MaterialTheme.typography.bodySmall,
                color = deltaColor
            )
        }

        if (showReorder) {
            Column {
                IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
