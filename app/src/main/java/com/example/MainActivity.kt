package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.SimulatorEngine
import com.example.firebase.configureAppCheck
import com.example.model.OrderSide
import com.example.ui.components.AiAssistantSheet
import com.example.ui.components.OrderBottomSheet
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.PortfolioAndOrdersScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StockDetailScreen
import com.example.ui.screens.ToolsFundsJournalScreen
import com.example.ui.screens.WatchlistScreen
import com.example.ui.theme.BrandPurple
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.XakhilendraTheme
import com.example.viewmodel.AiViewModel
import com.example.viewmodel.AuthViewModel
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.TradingUiState
import com.example.viewmodel.TradingViewModel
import java.util.Locale

private enum class MainTab(val label: String, val icon: ImageVector) {
    WATCHLIST("Watchlist", Icons.Filled.Star),
    PORTFOLIO("Portfolio", Icons.Filled.AccountBalanceWallet),
    CHAT("Chat", Icons.AutoMirrored.Filled.Chat),
    EXPLORE("Explore", Icons.Filled.Explore),
    PRO("Pro Hub", Icons.Filled.Build)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // CRITICAL: Configure Firebase App Check BEFORE setContent, ViewModels, or any Firebase call.
        configureAppCheck(this, intent)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val authVm: AuthViewModel = viewModel()
            val tradingVm: TradingViewModel = viewModel()
            val chatVm: ChatViewModel = viewModel()
            val aiVm: AiViewModel = viewModel()

            val authState by authVm.uiState.collectAsStateWithLifecycle()
            val tradingState by tradingVm.uiState.collectAsStateWithLifecycle()
            val chatState by chatVm.uiState.collectAsStateWithLifecycle()
            val aiState by aiVm.uiState.collectAsStateWithLifecycle()

            val activityContext = LocalContext.current

            LaunchedEffect(authState.showSplash) {
                if (!authState.showSplash && authState.user == null) {
                    authVm.trySilentSignIn(activityContext)
                }
            }

            LaunchedEffect(authState.user?.uid) {
                val user = authState.user
                if (user != null) {
                    tradingVm.bindUser(user.uid, authState.displayName, user.email.orEmpty())
                    chatVm.bindUser(user.uid, authState.displayName)
                } else {
                    tradingVm.unbindUser()
                    chatVm.unbindUser()
                }
            }

            LaunchedEffect(tradingState.isOnline, authState.user?.uid) {
                if (tradingState.isOnline && authState.user != null) {
                    chatVm.flushOfflineQueueIfOnline(true)
                }
            }

            XakhilendraTheme(themePreference = tradingState.themePreference) {
                when {
                    authState.showSplash -> SplashScreen()
                    authState.user == null -> LoginScreen(
                        isLoading = authState.isLoading,
                        errorMessage = authState.errorMessage,
                        onGoogleSignIn = { authVm.signInWithGoogle(activityContext) }
                    )
                    else -> XakhilendraMainShell(
                        uid = authState.user!!.uid,
                        displayName = authState.displayName,
                        avatarInitial = authState.avatarInitial,
                        email = authState.user!!.email.orEmpty(),
                        tradingState = tradingState,
                        chatState = chatState,
                        aiState = aiState,
                        quickAiPrompts = aiVm.quickPrompts,
                        tradingVm = tradingVm,
                        chatVm = chatVm,
                        aiVm = aiVm,
                        onSignOut = { authVm.signOut(activityContext) }
                    )
                }
            }
        }
    }
}

@Composable
private fun XakhilendraMainShell(
    uid: String,
    displayName: String,
    avatarInitial: String,
    email: String,
    tradingState: TradingUiState,
    chatState: com.example.viewmodel.ChatUiState,
    aiState: com.example.viewmodel.AiAssistantUiState,
    quickAiPrompts: List<String>,
    tradingVm: TradingViewModel,
    chatVm: ChatViewModel,
    aiVm: AiViewModel,
    onSignOut: () -> Unit
) {
    val tc = LocalTradingColors.current
    var activeTab by remember { mutableStateOf(MainTab.WATCHLIST) }
    var orderSheetSide by remember { mutableStateOf<OrderSide?>(null) }
    var showAiSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(tradingState.toastMessage) {
        tradingState.toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            tradingVm.clearToast()
        }
    }
    LaunchedEffect(chatState.statusMessage) {
        chatState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            chatVm.clearStatus()
        }
    }

    val selectedStock = tradingState.selectedStock

    Box(modifier = Modifier.fillMaxSize()) {
        if (selectedStock != null) {
            StockDetailScreen(
                stock = selectedStock,
                state = tradingState,
                onBack = { tradingVm.closeStockDetail() },
                onTimeframeChange = { tradingVm.setTimeframe(it) },
                onUpdateConfig = { tradingVm.updateChartConfig(it) },
                onAddDrawing = { tradingVm.addChartDrawing(it) },
                onClearDrawings = { tradingVm.clearDrawingsForSymbol(it) },
                onSetAlert = { sym, px -> tradingVm.setPriceAlert(sym, px) },
                onOpenOrderSheet = { side -> orderSheetSide = side },
                onOpenStockChat = { sym ->
                    tradingVm.closeStockDetail()
                    activeTab = MainTab.CHAT
                    chatVm.openStockRoom(sym)
                },
                onAskAi = { showAiSheet = true }
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 720.dp
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    containerColor = tc.bg,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        if (!(activeTab == MainTab.CHAT && chatState.activeRoomId != null)) {
                            ExtendedFloatingActionButton(
                                onClick = { showAiSheet = true },
                                containerColor = BrandPurple,
                                contentColor = Color.White,
                                icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                                text = { Text("Ask AI", fontWeight = FontWeight.SemiBold) },
                                modifier = Modifier.testTag("ask_ai_fab")
                            )
                        }
                    },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(containerColor = tc.card) {
                                MainTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = activeTab == tab,
                                        onClick = { activeTab = tab },
                                        icon = {
                                            if (tab == MainTab.CHAT && chatState.unreadBadgeCount > 0) {
                                                BadgedBox(badge = {
                                                    Badge(containerColor = BrandPurple) {
                                                        Text("${chatState.unreadBadgeCount}", color = Color.White)
                                                    }
                                                }) {
                                                    Icon(tab.icon, contentDescription = tab.label)
                                                }
                                            } else {
                                                Icon(tab.icon, contentDescription = tab.label)
                                            }
                                        },
                                        label = { Text(tab.label, fontSize = 10.sp) },
                                        modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = tc.card,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Spacer(modifier = Modifier.height(16.dp))
                                MainTab.entries.forEach { tab ->
                                    NavigationRailItem(
                                        selected = activeTab == tab,
                                        onClick = { activeTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            XakhilendraPurpleHeader(
                                avatarInitial = avatarInitial,
                                state = tradingState,
                                onToggleTheme = { tradingVm.toggleTheme() },
                                onOpenProfile = { activeTab = MainTab.PRO }
                            )

                            if (!tradingState.isOnline) {
                                Surface(color = WarningAmber.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.WifiOff, null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Offline · Reconnecting… Messages & state cached locally",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = WarningAmber
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                when (activeTab) {
                                    MainTab.WATCHLIST -> WatchlistScreen(
                                        state = tradingState,
                                        onSearchChange = { tradingVm.updateSearchQuery(it) },
                                        onFilterSelect = { tradingVm.setWatchlistFilter(it) },
                                        onSelectWatchlist = { tradingVm.selectNamedWatchlist(it) },
                                        onCreateWatchlist = { tradingVm.createWatchlist(it) },
                                        onToggleFavorite = { tradingVm.toggleFavorite(it) },
                                        onMoveStock = { wlId, sym, up -> tradingVm.moveStockInWatchlist(wlId, sym, up) },
                                        onOpenStock = { tradingVm.openStock(it) }
                                    )
                                    MainTab.PORTFOLIO -> PortfolioAndOrdersScreen(
                                        state = tradingState,
                                        onOpenStock = { tradingVm.openStock(it) },
                                        onExitPosition = { tradingVm.exitPosition(it) },
                                        onSquareOffAllIntraday = { tradingVm.squareOffAllIntraday() },
                                        onCancelOrder = { tradingVm.cancelOrder(it) },
                                        onShareTradeToChat = { card ->
                                            chatVm.shareTradeCard(card, tradingState.isOnline)
                                            activeTab = MainTab.CHAT
                                        }
                                    )
                                    MainTab.CHAT -> ChatScreen(
                                        chatState = chatState,
                                        currentUid = uid,
                                        stocks = tradingState.stocks,
                                        recentOrders = tradingState.orders,
                                        blockedUserIds = tradingState.blockedUserIds,
                                        isOnline = tradingState.isOnline,
                                        onOpenRoom = { chatVm.openRoom(it) },
                                        onOpenStockRoom = { chatVm.openStockRoom(it) },
                                        onStartDm = { chatVm.startDirectMessage(it) },
                                        onCloseRoom = { chatVm.closeActiveRoom() },
                                        onLoadMoreHistory = { chatVm.loadMoreHistory() },
                                        onTyping = { chatVm.onInputTyping(it) },
                                        onSendMessage = { chatVm.sendTextMessage(it, tradingState.isOnline) },
                                        onShareTradeCard = { chatVm.shareTradeCard(it, tradingState.isOnline) },
                                        onToggleReaction = { m, e -> chatVm.toggleReaction(m, e) },
                                        onSetReply = { chatVm.setReplyingTo(it) },
                                        onSetEdit = { chatVm.setEditingMessage(it) },
                                        onDeleteMessage = { chatVm.deleteMessage(it) },
                                        onReportMessage = { m, r -> chatVm.reportMessage(m, r) },
                                        onBlockUser = { tradingVm.blockUser(it) },
                                        onOpenStockDetail = { sym -> tradingVm.openStock(sym) },
                                        onDismissModBanner = { chatVm.clearModerationBanner() }
                                    )
                                    MainTab.EXPLORE -> ExploreScreen(
                                        state = tradingState,
                                        onOpenStock = { tradingVm.openStock(it) },
                                        onApplyIpo = { tradingVm.applyDemoIpo(it) },
                                        onToggleLeaderboardOptIn = { tradingVm.setLeaderboardOptIn(it) }
                                    )
                                    MainTab.PRO -> ToolsFundsJournalScreen(
                                        state = tradingState,
                                        userName = displayName,
                                        userEmail = email,
                                        onAddFunds = { tradingVm.addVirtualFunds(10_000.0) },
                                        onWithdrawFunds = { tradingVm.withdrawVirtualFunds(5_000.0) },
                                        onUpdateOrderJournal = { id, r, e, n -> tradingVm.updateOrderJournal(id, r, e, n) },
                                        onClearJournal = { tradingVm.clearJournal() },
                                        onDataSourceChange = { tradingVm.setDataSourceMode(it) },
                                        onToggleTheme = { tradingVm.toggleTheme() },
                                        onToggleMarketHours = { tradingVm.setEnforceMarketHours(it) },
                                        onExportAccountJson = { tradingVm.exportAccountJson() },
                                        onImportAccountJson = { tradingVm.importAccountJson(it) },
                                        onSignOut = onSignOut
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Order Bottom Sheet
        if (orderSheetSide != null && selectedStock != null) {
            OrderBottomSheet(
                stock = selectedStock,
                initialSide = orderSheetSide!!,
                availableFunds = tradingState.funds,
                onDismiss = { orderSheetSide = null },
                onSubmitOrder = { side, qty, orderType, prodType, limitPx, tgtPx, slPx, trailOff, reason, emo ->
                    tradingVm.placeOrder(
                        symbol = selectedStock.symbol,
                        side = side,
                        quantity = qty,
                        orderType = orderType,
                        productType = prodType,
                        limitOrTriggerPrice = limitPx,
                        targetPrice = tgtPx,
                        stopLossPrice = slPx,
                        trailingOffset = trailOff,
                        reasonTag = reason,
                        emotionTag = emo
                    )
                    orderSheetSide = null
                }
            )
        }

        // Streaming Gemini AI Assistant Sheet
        if (showAiSheet) {
            val ctxSnapshot = remember(tradingState.selectedSymbol, tradingState.activeCandles.size, tradingState.orders.size, tradingState.funds) {
                tradingVm.buildAiContextSnapshot()
            }
            AiAssistantSheet(
                aiState = aiState,
                quickPrompts = quickAiPrompts,
                contextSnapshot = ctxSnapshot,
                onAsk = { prompt -> aiVm.ask(prompt, tradingVm.buildAiContextSnapshot()) },
                onDismissError = { aiVm.clearError() },
                onDismiss = { showAiSheet = false }
            )
        }
    }
}

@Composable
private fun XakhilendraPurpleHeader(
    avatarInitial: String,
    state: TradingUiState,
    onToggleTheme: () -> Unit,
    onOpenProfile: () -> Unit
) {
    val tc = LocalTradingColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BrandPurple)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "XAKHILENDRA",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                fontSize = 18.sp
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f))
                        .testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Brightness6,
                        contentDescription = "Toggle light or dark theme",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f))
                        .clickable(onClick = onOpenProfile)
                        .testTag("profile_avatar_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(avatarInitial, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }

        Text(
            text = state.providerStatus.statusNote.uppercase(Locale.US),
            color = Color.White.copy(alpha = 0.82f),
            fontSize = 10.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
        )

        // NIFTY 50 & SENSEX index cards
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            state.indices.take(2).forEach { idx ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(idx.name, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                    Text(
                        text = SimulatorEngine.formatIndexValue(idx.value),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Text(
                        text = String.format(Locale.US, "%+.2f%%", idx.changePct),
                        color = if (idx.isUp) Color(0xFF7CF7CB) else Color(0xFFFFB2AE),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
