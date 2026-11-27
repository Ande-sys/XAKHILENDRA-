package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firestore.ChatRepository
import com.example.domain.ChatModeration
import com.example.domain.SimulatorEngine
import com.example.model.ChatMessage
import com.example.model.ChatRoomType
import com.example.model.PublicTraderProfile
import com.example.model.SharedTradeCard
import com.example.model.StockItem
import com.example.model.TradeOrder
import com.example.ui.theme.BrandPurple
import com.example.ui.theme.BrandPurpleSoft
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.ChatUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatScreen(
    chatState: ChatUiState,
    currentUid: String,
    stocks: List<StockItem>,
    recentOrders: List<TradeOrder>,
    blockedUserIds: Set<String>,
    isOnline: Boolean,
    onOpenRoom: (String) -> Unit,
    onOpenStockRoom: (String) -> Unit,
    onStartDm: (PublicTraderProfile) -> Unit,
    onCloseRoom: () -> Unit,
    onLoadMoreHistory: () -> Unit,
    onTyping: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onShareTradeCard: (SharedTradeCard) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onSetReply: (ChatMessage?) -> Unit,
    onSetEdit: (ChatMessage?) -> Unit,
    onDeleteMessage: (ChatMessage) -> Unit,
    onReportMessage: (ChatMessage, String) -> Unit,
    onBlockUser: (String) -> Unit,
    onOpenStockDetail: (String) -> Unit,
    onDismissModBanner: () -> Unit
) {
    if (chatState.activeRoomId != null) {
        BackHandler(onBack = onCloseRoom)
        ChatRoomDetailView(
            chatState = chatState,
            currentUid = currentUid,
            stocks = stocks,
            recentOrders = recentOrders,
            blockedUserIds = blockedUserIds,
            isOnline = isOnline,
            onBack = onCloseRoom,
            onLoadMoreHistory = onLoadMoreHistory,
            onTyping = onTyping,
            onSendMessage = onSendMessage,
            onShareTradeCard = onShareTradeCard,
            onToggleReaction = onToggleReaction,
            onSetReply = onSetReply,
            onSetEdit = onSetEdit,
            onDeleteMessage = onDeleteMessage,
            onReportMessage = onReportMessage,
            onBlockUser = onBlockUser,
            onOpenStockDetail = onOpenStockDetail,
            onDismissModBanner = onDismissModBanner
        )
    } else {
        ChatLobbyView(
            chatState = chatState,
            onOpenRoom = onOpenRoom,
            onOpenStockRoom = onOpenStockRoom,
            onStartDm = onStartDm
        )
    }
}

@Composable
private fun ChatLobbyView(
    chatState: ChatUiState,
    onOpenRoom: (String) -> Unit,
    onOpenStockRoom: (String) -> Unit,
    onStartDm: (PublicTraderProfile) -> Unit
) {
    val tc = LocalTradingColors.current
    val quickStockRooms = listOf("RELIANCE", "TCS", "HDFCBANK", "INFY", "TATAMOTORS", "ZOMATO", "SBIN")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        item {
            Surface(
                color = BrandPurple.copy(alpha = 0.1f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Chats are for learning. Not investment advice. Tip-selling & guaranteed-profit claims are blocked.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Online Traders for 1-to-1 DMs
        if (chatState.onlineTraders.isNotEmpty()) {
            item {
                Text(
                    text = "Traders · Tap for 1-to-1 DM",
                    style = MaterialTheme.typography.titleSmall,
                    color = tc.muted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(chatState.onlineTraders, key = { it.uid }) { trader ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(64.dp)
                                .clickable { onStartDm(trader) }
                        ) {
                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(BrandPurple),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(trader.avatarInitial, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(if (trader.online) tc.up else tc.muted)
                                        .align(Alignment.BottomEnd)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = trader.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Quick Stock Rooms
        item {
            Text(
                text = "Stock Rooms",
                style = MaterialTheme.typography.titleSmall,
                color = tc.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickStockRooms) { sym ->
                    AssistChip(
                        onClick = { onOpenStockRoom(sym) },
                        leadingIcon = { Icon(Icons.Filled.Tag, null, modifier = Modifier.size(15.dp)) },
                        label = { Text(sym, fontSize = 12.sp) }
                    )
                }
            }
        }

        // Global Market Talk shortcut if not yet loaded
        item {
            Text(
                text = "Active Rooms",
                style = MaterialTheme.typography.titleSmall,
                color = tc.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        if (chatState.rooms.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tc.card)
                        .clickable { onOpenRoom(ChatRepository.GLOBAL_ROOM_ID) }
                        .padding(16.dp)
                        .testTag("room_global_market_talk"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(BrandPurple),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Forum, contentDescription = null, tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Market Talk", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Global learning room · Tap to join", style = MaterialTheme.typography.bodySmall, color = tc.muted)
                    }
                }
            }
        } else {
            items(chatState.rooms, key = { it.roomId }) { room ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tc.card)
                        .clickable { onOpenRoom(room.roomId) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("room_${room.roomId}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                when (room.type) {
                                    ChatRoomType.GLOBAL -> BrandPurple
                                    ChatRoomType.STOCK -> BrandPurpleSoft
                                    ChatRoomType.DM -> tc.up
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (room.type) {
                                ChatRoomType.GLOBAL -> "M"
                                ChatRoomType.STOCK -> "#"
                                ChatRoomType.DM -> "DM"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(room.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = room.lastMessage.ifBlank { "Tap to chat" },
                            style = MaterialTheme.typography.bodySmall,
                            color = tc.muted,
                            maxLines = 1
                        )
                    }
                    if (room.unreadCount > 0) {
                        Badge(containerColor = BrandPurple) {
                            Text("${room.unreadCount}", color = Color.White)
                        }
                    }
                }
                HorizontalDivider(color = tc.line)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatRoomDetailView(
    chatState: ChatUiState,
    currentUid: String,
    stocks: List<StockItem>,
    recentOrders: List<TradeOrder>,
    blockedUserIds: Set<String>,
    isOnline: Boolean,
    onBack: () -> Unit,
    onLoadMoreHistory: () -> Unit,
    onTyping: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onShareTradeCard: (SharedTradeCard) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onSetReply: (ChatMessage?) -> Unit,
    onSetEdit: (ChatMessage?) -> Unit,
    onDeleteMessage: (ChatMessage) -> Unit,
    onReportMessage: (ChatMessage, String) -> Unit,
    onBlockUser: (String) -> Unit,
    onOpenStockDetail: (String) -> Unit,
    onDismissModBanner: () -> Unit
) {
    val tc = LocalTradingColors.current
    val room = chatState.activeRoom
    val stockMap = remember(stocks) { stocks.associateBy { it.symbol } }
    val validSymbols = remember(stocks) { stocks.map { it.symbol }.toSet() }
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }
    val listState = rememberLazyListState()

    var textInput by remember(chatState.editingMessage?.id) {
        mutableStateOf(chatState.editingMessage?.text.orEmpty())
    }
    var actionTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var showShareTradePicker by remember { mutableStateOf(false) }

    val visibleMessages = remember(chatState.messages, blockedUserIds) {
        chatState.messages.filterNot { it.senderId in blockedUserIds }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    val activeTypers = remember(room?.typingUsers) {
        val now = System.currentTimeMillis()
        room?.typingUsers?.filterValues { now - it < 5000L }?.keys?.toList().orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tc.bg)
    ) {
        // Room Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tc.card)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to chat rooms")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(room?.name ?: "Chat", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = if (activeTypers.isNotEmpty()) "${activeTypers.joinToString(", ")} typing…"
                    else "Chats are for learning · Not investment advice",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (activeTypers.isNotEmpty()) MaterialTheme.colorScheme.primary else tc.muted
                )
            }
            IconButton(
                onClick = { showShareTradePicker = true },
                modifier = Modifier.testTag("chat_share_trade_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = "Share my practice trade", tint = MaterialTheme.colorScheme.primary)
            }
        }
        HorizontalDivider(color = tc.line)

        if (!isOnline) {
            Surface(color = WarningAmber.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Reconnecting… New messages will be queued locally.",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarningAmber,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }

        if (!chatState.moderationBanner.isNullOrBlank()) {
            Surface(color = tc.down.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Warning, null, tint = tc.down, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = chatState.moderationBanner,
                        style = MaterialTheme.typography.labelSmall,
                        color = tc.down,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissModBanner, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss warning", tint = tc.down, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (visibleMessages.size >= chatState.messagePageLimit) {
                item {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = onLoadMoreHistory) {
                            Text("Load older messages (+30)")
                        }
                    }
                }
            }

            if (visibleMessages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No messages yet. Mention stocks like \$TCS or #RELIANCE for live price chips!",
                            style = MaterialTheme.typography.bodySmall,
                            color = tc.muted
                        )
                    }
                }
            }

            items(visibleMessages, key = { it.id }) { msg ->
                val isMine = msg.senderId == currentUid
                val mentionedSymbols = remember(msg.text, validSymbols) {
                    ChatModeration.extractStockSymbols(msg.text, validSymbols)
                }
                val isScamFlagged = remember(msg.text) { ChatModeration.containsScamWarning(msg.text) }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        color = if (isMine) BrandPurple else tc.card,
                        shape = RoundedCornerShape(
                            topStart = 14.dp,
                            topEnd = 14.dp,
                            bottomStart = if (isMine) 14.dp else 4.dp,
                            bottomEnd = if (isMine) 4.dp else 14.dp
                        ),
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .clickable { if (!msg.deleted) actionTarget = msg }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            if (!isMine) {
                                Text(
                                    text = msg.senderName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandPurpleSoft
                                )
                            }
                            if (msg.replyToSnippet.isNotBlank()) {
                                Surface(
                                    color = Color.Black.copy(alpha = if (isMine) 0.2f else 0.06f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "↩ ${msg.replyToSnippet}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isMine) Color.White.copy(alpha = 0.85f) else tc.muted,
                                        modifier = Modifier.padding(6.dp),
                                        maxLines = 1
                                    )
                                }
                            }

                            Text(
                                text = msg.text,
                                color = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                                fontStyle = if (msg.deleted) FontStyle.Italic else FontStyle.Normal
                            )

                            // Shared Trade Card
                            msg.tradeCard?.let { card ->
                                Spacer(modifier = Modifier.height(6.dp))
                                val isBuy = card.side == "BUY"
                                Surface(
                                    color = if (isMine) Color.White.copy(alpha = 0.14f) else tc.bg,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenStockDetail(card.symbol) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "${card.side} ${card.symbol} · ${card.productType}",
                                                fontWeight = FontWeight.Bold,
                                                color = if (isBuy) tc.up else tc.down,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = "${card.quantity} qty @ ${SimulatorEngine.formatInr(card.price)} (Paper)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isMine) Color.White else tc.muted
                                            )
                                        }
                                        Text(
                                            text = "View →",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isMine) Color.White else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }

                            // Tappable $TCS / #TCS live stock chips
                            if (mentionedSymbols.isNotEmpty() && !msg.deleted) {
                                Spacer(modifier = Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    mentionedSymbols.forEach { sym ->
                                        val s = stockMap[sym] ?: return@forEach
                                        Surface(
                                            color = if (isMine) Color.White.copy(alpha = 0.18f) else tc.bg,
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.clickable { onOpenStockDetail(sym) }
                                        ) {
                                            Text(
                                                text = String.format(
                                                    Locale.US,
                                                    "$%s ₹%.1f (%+.1f%%)",
                                                    s.symbol,
                                                    s.price,
                                                    s.changePct
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (s.isUp) tc.up else tc.down,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (isScamFlagged && !msg.deleted) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "⚠ Auto-warning: Ignore guaranteed-profit or external tip claims.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarningAmber
                                )
                            }

                            // Timestamp + Edited + Sent/Delivered/Read ticks
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (msg.edited && !msg.deleted) {
                                    Text(
                                        text = "edited · ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isMine) Color.White.copy(alpha = 0.7f) else tc.muted
                                    )
                                }
                                Text(
                                    text = timeFmt.format(Date(msg.createdAtMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMine) Color.White.copy(alpha = 0.75f) else tc.muted
                                )
                                if (isMine) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    val tickIcon = when {
                                        msg.pendingOffline -> Icons.Filled.Schedule
                                        msg.readBy.size > 1 -> Icons.Filled.DoneAll
                                        else -> Icons.Filled.Done
                                    }
                                    val tickTint = if (msg.readBy.size > 1) Color(0xFF9DF5D6) else Color.White.copy(alpha = 0.8f)
                                    Icon(tickIcon, contentDescription = "Delivery status", tint = tickTint, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }

                    // Emoji Reactions Bar
                    if (msg.reactions.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(top = 3.dp)
                        ) {
                            msg.reactions.forEach { (emoji, users) ->
                                Surface(
                                    color = tc.card,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.clickable { onToggleReaction(msg, emoji) }
                                ) {
                                    Text(
                                        text = "$emoji ${users.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Reply or Edit bar
        if (chatState.replyingTo != null || chatState.editingMessage != null) {
            Surface(color = tc.card, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = chatState.editingMessage?.let { "Editing message" }
                            ?: "Replying to ${chatState.replyingTo?.senderName}: ${chatState.replyingTo?.text?.take(40)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onSetReply(null); onSetEdit(null); textInput = "" },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel reply or edit", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tc.card)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = textInput,
                onValueChange = {
                    textInput = it
                    room?.roomId?.let(onTyping)
                },
                placeholder = { Text("Message (use \$TCS for live chip)…", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_message_input")
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = {
                    if (textInput.isNotBlank()) {
                        onSendMessage(textInput)
                        textInput = ""
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(BrandPurple)
                    .testTag("chat_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send chat message", tint = Color.White)
            }
        }
    }

    // Message Action Dialog (React, Reply, Edit/Delete, Report/Block)
    actionTarget?.let { target ->
        val isMine = target.senderId == currentUid
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(target.senderName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("👍", "🔥", "📈", "💡").forEach { emoji ->
                            Surface(
                                color = tc.bg,
                                shape = CircleShape,
                                modifier = Modifier.clickable {
                                    onToggleReaction(target, emoji)
                                    actionTarget = null
                                }
                            ) {
                                Text(emoji, fontSize = 20.sp, modifier = Modifier.padding(8.dp))
                            }
                        }
                    }
                    TextButton(onClick = { onSetReply(target); actionTarget = null }) {
                        Icon(Icons.AutoMirrored.Filled.Reply, null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reply")
                    }
                    if (isMine) {
                        TextButton(onClick = { onSetEdit(target); actionTarget = null }) {
                            Icon(Icons.Filled.Edit, null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Edit message")
                        }
                        TextButton(onClick = { onDeleteMessage(target); actionTarget = null }) {
                            Icon(Icons.Filled.Delete, null, tint = tc.down)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Delete message", color = tc.down)
                        }
                    } else {
                        TextButton(onClick = {
                            onReportMessage(target, "Reported from mobile chat for spam/abuse")
                            actionTarget = null
                        }) {
                            Icon(Icons.Filled.Flag, null, tint = WarningAmber)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Report message")
                        }
                        TextButton(onClick = {
                            onBlockUser(target.senderId)
                            actionTarget = null
                        }) {
                            Icon(Icons.Filled.Block, null, tint = tc.down)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Block ${target.senderName}", color = tc.down)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTarget = null }) { Text("Close") }
            }
        )
    }

    // Share My Practice Trade Picker
    if (showShareTradePicker) {
        AlertDialog(
            onDismissRequest = { showShareTradePicker = false },
            title = { Text("Share a Practice Trade") },
            text = {
                if (recentOrders.isEmpty()) {
                    Text("Place a paper trade first, then share it as a card here.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        recentOrders.take(6).forEach { ord ->
                            Surface(
                                color = tc.bg,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onShareTradeCard(
                                            SharedTradeCard(
                                                symbol = ord.symbol,
                                                side = ord.side.label,
                                                quantity = ord.quantity,
                                                price = ord.price,
                                                productType = ord.productType.label
                                            )
                                        )
                                        showShareTradePicker = false
                                    }
                            ) {
                                Text(
                                    text = "${ord.side.label} ${ord.quantity} ${ord.symbol} @ ${SimulatorEngine.formatInr(ord.price)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showShareTradePicker = false }) { Text("Close") }
            }
        )
    }
}
