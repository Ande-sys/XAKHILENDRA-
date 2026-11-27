package com.example.model

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class AiContextSnapshot(
    val activeSymbol: String?,
    val activeStockName: String?,
    val activePrice: Double?,
    val activeChangePct: Double?,
    val timeframeLabel: String,
    val latestCandlesSummary: String,
    val rsi14: Double?,
    val ma20: Double?,
    val signalLabel: String?,
    val virtualFunds: Double,
    val portfolioSummary: String,
    val lastTradeSummary: String
)

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Streaming : AiUiState
    data class Error(val message: String) : AiUiState
}
