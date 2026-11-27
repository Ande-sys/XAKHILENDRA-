package com.example.domain

import com.example.model.ModerationResult

object ChatModeration {

    private const val RATE_LIMIT_MAX_MSGS = 5
    private const val RATE_LIMIT_WINDOW_MS = 10_000L

    private val recentTimestamps = ArrayDeque<Long>()

    private val profanityRegex = Regex(
        pattern = "\\b(fuck|shit|bastard|bitch|asshole|idiot|stupid|scammer|chutiya|mc|bc)\\b",
        option = RegexOption.IGNORE_CASE
    )

    private val scamPatterns = listOf(
        Regex("guaranteed\\s+profit", RegexOption.IGNORE_CASE),
        Regex("sure\\s*-?\\s*shot", RegexOption.IGNORE_CASE),
        Regex("100%\\s*(profit|accuracy|sure)", RegexOption.IGNORE_CASE),
        Regex("(join|dm|ping).*(telegram|whatsapp|wa\\.me|t\\.me)", RegexOption.IGNORE_CASE),
        Regex("(telegram|whatsapp|t\\.me|wa\\.me).*(tips|calls|channel|group|paid)", RegexOption.IGNORE_CASE),
        Regex("paid\\s+(tips|calls|advisory|signals)", RegexOption.IGNORE_CASE),
        Regex("double\\s+your\\s+money", RegexOption.IGNORE_CASE)
    )

    private val stockTagRegex = Regex("[\\$#]([A-Z]{2,15})\\b")

    fun sanitizeInput(raw: String, maxLength: Int = 1000): String {
        return raw
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
            .replace("<", "‹")
            .replace(">", "›")
            .trim()
            .take(maxLength)
    }

    fun evaluateMessage(raw: String, nowMs: Long = System.currentTimeMillis()): ModerationResult {
        // 1. Rate limit check (5 msgs / 10 s)
        while (recentTimestamps.isNotEmpty() && nowMs - recentTimestamps.first() > RATE_LIMIT_WINDOW_MS) {
            recentTimestamps.removeFirst()
        }
        if (recentTimestamps.size >= RATE_LIMIT_MAX_MSGS) {
            return ModerationResult(
                allowed = false,
                sanitizedText = "",
                blockReason = "Slow down — limit is 5 messages per 10 seconds."
            )
        }

        val cleaned = sanitizeInput(raw)
        if (cleaned.isBlank()) {
            return ModerationResult(
                allowed = false,
                sanitizedText = "",
                blockReason = "Enter a message before sending."
            )
        }

        // 2. Profanity masking
        val filtered = profanityRegex.replace(cleaned) { match ->
            "*".repeat(match.value.length.coerceAtLeast(3))
        }

        // 3. Scam / tip-selling detection
        val isScamFlagged = scamPatterns.any { it.containsMatchIn(cleaned) }
        val warning = if (isScamFlagged) {
            "Safety alert: Guaranteed-profit claims or Telegram/WhatsApp tip selling are prohibited. Educational discussion only."
        } else null

        recentTimestamps.addLast(nowMs)
        return ModerationResult(
            allowed = true,
            sanitizedText = filtered,
            warningBanner = warning
        )
    }

    fun containsScamWarning(text: String): Boolean =
        scamPatterns.any { it.containsMatchIn(text) }

    fun extractStockSymbols(text: String, validSymbols: Set<String>): List<String> {
        return stockTagRegex.findAll(text)
            .map { it.groupValues[1].uppercase() }
            .filter { it in validSymbols }
            .distinct()
            .toList()
    }
}
