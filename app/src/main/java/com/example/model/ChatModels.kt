package com.example.model

enum class ChatRoomType(val wireValue: String) {
    GLOBAL("global"),
    STOCK("stock"),
    DM("dm");

    companion object {
        fun fromWire(value: String?): ChatRoomType = when (value) {
            "stock" -> STOCK
            "dm" -> DM
            else -> GLOBAL
        }
    }
}

data class PublicTraderProfile(
    val uid: String,
    val displayName: String,
    val avatarInitial: String,
    val online: Boolean,
    val lastSeenAtMs: Long
)

data class ChatRoom(
    val roomId: String,
    val name: String,
    val type: ChatRoomType,
    val symbol: String = "",
    val participants: List<String> = emptyList(),
    val lastMessage: String = "",
    val lastMessageAtMs: Long = 0L,
    val typingUsers: Map<String, Long> = emptyMap(),
    val unreadCount: Int = 0
)

data class SharedTradeCard(
    val symbol: String,
    val side: String,
    val quantity: Int,
    val price: Double,
    val productType: String = "Delivery"
)

data class ChatMessage(
    val id: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val senderInitial: String,
    val text: String,
    val replyToId: String = "",
    val replyToSnippet: String = "",
    val tradeCard: SharedTradeCard? = null,
    val reactions: Map<String, List<String>> = emptyMap(),
    val readBy: List<String> = emptyList(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val pendingOffline: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ModerationResult(
    val allowed: Boolean,
    val sanitizedText: String,
    val warningBanner: String? = null,
    val blockReason: String? = null
)
