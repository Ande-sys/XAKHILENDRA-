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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SimulatorEngine
import com.example.ui.theme.BrandPurple
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.TradingUiState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

@Composable
fun ExploreScreen(
    state: TradingUiState,
    onOpenStock: (String) -> Unit,
    onApplyIpo: (Int) -> Unit,
    onToggleLeaderboardOptIn: (Boolean) -> Unit
) {
    val tc = LocalTradingColors.current
    val sectors = remember(state.stocks) { SimulatorEngine.computeSectorHeatmap(state.stocks) }
    val niftySpot = state.indices.firstOrNull()?.value ?: 24850.0
    val optionsChain = remember((niftySpot / 5).toInt()) { SimulatorEngine.buildNiftyOptionsChain(niftySpot) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        // 1. Sector Heatmap
        item {
            SectionTitle("Sector Heatmap")
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sectors.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        row.forEach { tile ->
                            val bg = (if (tile.avgChangePct >= 0) tc.up else tc.down)
                                .copy(alpha = min(1f, (0.58f + abs(tile.avgChangePct).toFloat() / 3f)))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .clickable { tile.symbols.firstOrNull()?.let(onOpenStock) }
                                    .padding(vertical = 12.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(tile.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        String.format(Locale.US, "%+.2f%%", tile.avgChangePct),
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }

        // 2. Weekly Paper-Trading Leaderboard (Opt-in Firestore)
        item {
            SectionTitle("Weekly Paper Leaderboard · ${SimulatorEngine.currentWeekId()}")
            Surface(
                color = tc.card,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Join Weekly Leaderboard", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Opt-in virtual return % ranking (paper money only)",
                                style = MaterialTheme.typography.labelSmall,
                                color = tc.muted
                            )
                        }
                        Switch(
                            checked = state.leaderboardOptIn,
                            onCheckedChange = onToggleLeaderboardOptIn
                        )
                    }
                    HorizontalDivider(color = tc.line, modifier = Modifier.padding(vertical = 8.dp))
                    if (state.leaderboard.isEmpty()) {
                        Text(
                            text = "Toggle opt-in above to appear on this week's virtual leaderboard.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tc.muted
                        )
                    } else {
                        state.leaderboard.take(8).forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.EmojiEvents,
                                    contentDescription = null,
                                    tint = if (idx == 0) Color(0xFFE9A23B) else tc.muted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("#${idx + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.width(26.dp))
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(BrandPurple),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(entry.avatarInitial, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${entry.totalTrades} trades · Win ${String.format(Locale.US, "%.0f%%", entry.winRate)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tc.muted
                                    )
                                }
                                Text(
                                    text = String.format(Locale.US, "%+.2f%%", entry.returnPct),
                                    color = if (entry.returnPct >= 0) tc.up else tc.down,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. NIFTY Options Chain (Demo)
        item {
            SectionTitle("NIFTY Options Chain · Weekly Expiry", badge = "Demo")
            Surface(
                color = tc.card,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("Call LTP", style = MaterialTheme.typography.labelSmall, color = tc.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        Text("Strike", style = MaterialTheme.typography.labelSmall, color = tc.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        Text("Put LTP", style = MaterialTheme.typography.labelSmall, color = tc.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                    optionsChain.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (row.isAtm) BrandPurple.copy(alpha = 0.12f) else Color.Transparent)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(String.format(Locale.US, "%.2f", row.callLtp), color = tc.up, textAlign = TextAlign.Center, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text(
                                text = if (row.isAtm) "${row.strike} ATM" else "${row.strike}",
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(String.format(Locale.US, "%.2f", row.putLtp), color = tc.down, textAlign = TextAlign.Center, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // 4. Upcoming IPOs (Demo)
        item { SectionTitle("Upcoming IPOs", badge = "Demo") }
        itemsIndexed(state.ipos) { idx, ipo ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tc.card)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(ipo.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Price band ${ipo.priceBand} · ${ipo.dates}", style = MaterialTheme.typography.bodySmall, color = tc.muted)
                }
                TextButton(onClick = { onApplyIpo(idx) }, enabled = !ipo.applied) {
                    Text(if (ipo.applied) "Applied (Demo)" else "Apply")
                }
            }
            HorizontalDivider(color = tc.line)
        }

        // 5. Market News
        item {
            val isDemoNews = state.news.firstOrNull()?.isDemo ?: true
            SectionTitle("Market News", badge = if (isDemoNews) "Demo" else "Delayed Feed")
        }
        itemsIndexed(state.news) { _, item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tc.card)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(2.dp))
                Text("${item.source} · ${item.timeAgo}", style = MaterialTheme.typography.labelSmall, color = tc.muted)
            }
            HorizontalDivider(color = tc.line)
        }
    }
}

@Composable
private fun SectionTitle(title: String, badge: String? = null) {
    val tc = LocalTradingColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = tc.muted)
        if (badge != null) {
            Surface(color = tc.card, shape = RoundedCornerShape(6.dp)) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}
