package com.example.data.ai

import com.example.firebase.FirebaseProvider
import com.example.model.AiContextSnapshot
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

class AiAssistantRepository {

    companion object {
        private const val MODEL_NAME = "gemini-3.8-flash"
        private const val TIMEOUT_MS = 60_000L
        private const val REQUIRED_DISCLAIMER = "Paper trading · Not investment advice."

        private const val SYSTEM_PROMPT = """
You are the built-in educational trading mentor inside XAKHILENDRA Pro, a virtual-money Indian stock market paper-trading simulator.
Rules you MUST always obey:
1. Explain charts, candlesticks, RSI, MA/EMA, Bollinger Bands, MACD, VWAP, Supertrend, risk management, stop-loss placement, and position sizing in clear, beginner-friendly language.
2. Support both English and Hinglish naturally (mirror the user's language if they write in Hinglish).
3. STRICTLY FORBIDDEN: Never give guaranteed price predictions, sure-shot calls, personalised buy/sell recommendations, or any claim of certainty.
4. Always frame ideas as educational concepts and risk-management practices on simulated/paper trades.
5. Keep answers concise, structured with short bullets, and ALWAYS end your response on a new line with:
Paper trading · Not investment advice.
"""
    }

    private val model by lazy {
        FirebaseProvider.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.5f
                maxOutputTokens = 700
            },
            systemInstruction = content { text(SYSTEM_PROMPT) }
        )
    }

    fun streamReply(userPrompt: String, ctx: AiContextSnapshot): Flow<String> = flow {
        val contextBlock = buildString {
            appendLine("=== CURRENT SIMULATOR CONTEXT (VIRTUAL MONEY ONLY) ===")
            if (ctx.activeSymbol != null) {
                appendLine("Selected Stock: ${ctx.activeSymbol} (${ctx.activeStockName.orEmpty()})")
                ctx.activePrice?.let {
                    appendLine("Current Price: ₹${String.format(java.util.Locale.US, "%.2f", it)} (${String.format(java.util.Locale.US, "%+.2f", ctx.activeChangePct ?: 0.0)}%)")
                }
                appendLine("Timeframe: ${ctx.timeframeLabel}")
                appendLine("Recent Candles: ${ctx.latestCandlesSummary}")
                ctx.rsi14?.let { appendLine("RSI(14): ${String.format(java.util.Locale.US, "%.1f", it)}") }
                ctx.ma20?.let { appendLine("MA(20): ₹${String.format(java.util.Locale.US, "%.2f", it)}") }
                ctx.signalLabel?.let { appendLine("Indicator Summary: ${ctx.signalLabel}") }
            } else {
                appendLine("Selected Stock: None (User is on main screen)")
            }
            appendLine("Available Virtual Funds: ₹${String.format(java.util.Locale.US, "%.2f", ctx.virtualFunds)}")
            appendLine("Virtual Portfolio: ${ctx.portfolioSummary}")
            appendLine("Last Practice Trade: ${ctx.lastTradeSummary}")
            appendLine("=== USER QUESTION ===")
            append(userPrompt)
        }

        val accumulated = StringBuilder()
        withTimeout(TIMEOUT_MS) {
            model.generateContentStream(content { text(contextBlock) }).collect { chunk ->
                val piece = chunk.text
                if (!piece.isNullOrEmpty()) {
                    accumulated.append(piece)
                    emit(accumulated.toString())
                }
            }
        }
        val finalText = accumulated.toString().trim()
        if (finalText.isNotEmpty() && !finalText.contains("Not investment advice", ignoreCase = true)) {
            emit("$finalText\n\n$REQUIRED_DISCLAIMER")
        }
    }
}
