package com.example.data.firestore

import android.content.Context
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.local.PendingChatEntity
import com.example.firebase.FirebaseProvider
import com.example.model.ChatMessage
import com.example.model.ChatRoom
import com.example.model.ChatRoomType
import com.example.model.PublicTraderProfile
import com.example.model.SharedTradeCard
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.util.UUID

private const val TAG = "ChatRepository"

class ChatRepository(private val context: Context) {

    companion object {
        const val GLOBAL_ROOM_ID = "global_market_talk"
        const val PAGE_SIZE = 30L
    }

    private val firestore get() = FirebaseProvider.firestore(context)
    private val pendingDao get() = AppDatabase.getInstance(context).pendingChatDao()

    suspend fun ensureGlobalRoomExists() {
        runCatching {
            val ref = firestore.collection("chatRooms").document(GLOBAL_ROOM_ID)
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "roomId" to GLOBAL_ROOM_ID,
                        "name" to "Market Talk",
                        "type" to ChatRoomType.GLOBAL.wireValue,
                        "symbol" to "",
                        "participants" to emptyList<String>(),
                        "lastMessage" to "Welcome to XAKHILENDRA Market Talk!",
                        "lastMessageAt" to Timestamp.now(),
                        "typingUsers" to emptyMap<String, Any>()
                    )
                ).await()
            }
        }.onFailure {
            Log.w(TAG, "Ensure global room deferred: ${it.message}")
        }
    }

    suspend fun ensureStockRoom(symbol: String): String {
        val cleanSym = symbol.uppercase().trim()
        val roomId = "stock_$cleanSym"
        runCatching {
            val ref = firestore.collection("chatRooms").document(roomId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "roomId" to roomId,
                        "name" to "#$cleanSym",
                        "type" to ChatRoomType.STOCK.wireValue,
                        "symbol" to cleanSym,
                        "participants" to emptyList<String>(),
                        "lastMessage" to "Discuss #$cleanSym setups & levels",
                        "lastMessageAt" to Timestamp.now(),
                        "typingUsers" to emptyMap<String, Any>()
                    )
                ).await()
            }
        }.onFailure {
            Log.w(TAG, "Ensure stock room deferred: ${it.message}")
        }
        return roomId
    }

    suspend fun ensureDmRoom(myUid: String, myName: String, other: PublicTraderProfile): String {
        val sorted = listOf(myUid, other.uid).sorted()
        val roomId = "dm_${sorted[0]}_${sorted[1]}"
        runCatching {
            val ref = firestore.collection("chatRooms").document(roomId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(
                    mapOf(
                        "roomId" to roomId,
                        "name" to "${myName.take(30)} & ${other.displayName.take(30)}",
                        "type" to ChatRoomType.DM.wireValue,
                        "symbol" to "",
                        "participants" to sorted,
                        "lastMessage" to "Direct message started",
                        "lastMessageAt" to Timestamp.now(),
                        "typingUsers" to emptyMap<String, Any>()
                    )
                ).await()
            }
        }.onFailure {
            Log.w(TAG, "Ensure DM room failed: ${it.message}")
        }
        return roomId
    }

    fun observePublicRooms(): Flow<List<ChatRoom>> = callbackFlow {
        val reg = firestore.collection("chatRooms")
            .whereIn("type", listOf("global", "stock"))
            .orderBy("lastMessageAt", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Public rooms listener error: ${err.message}")
                    return@addSnapshotListener
                }
                val rooms = snap?.documents?.mapNotNull { parseRoom(it) } ?: emptyList()
                trySend(rooms)
            }
        awaitClose { reg.remove() }
    }

    fun observeDmRooms(uid: String): Flow<List<ChatRoom>> = callbackFlow {
        val reg = firestore.collection("chatRooms")
            .whereEqualTo("type", "dm")
            .whereArrayContains("participants", uid)
            .orderBy("lastMessageAt", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "DM rooms listener error: ${err.message}")
                    return@addSnapshotListener
                }
                val rooms = snap?.documents?.mapNotNull { parseRoom(it) } ?: emptyList()
                trySend(rooms)
            }
        awaitClose { reg.remove() }
    }

    fun observeOnlineTraders(): Flow<List<PublicTraderProfile>> = callbackFlow {
        val reg = firestore.collection("publicProfiles")
            .orderBy("lastSeenAt", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Online traders listener error: ${err.message}")
                    return@addSnapshotListener
                }
                val traders = snap?.documents?.map { d ->
                    PublicTraderProfile(
                        uid = d.getString("uid") ?: d.id,
                        displayName = d.getString("displayName") ?: "Trader",
                        avatarInitial = d.getString("avatarInitial") ?: "X",
                        online = d.getBoolean("online") ?: false,
                        lastSeenAtMs = d.getTimestamp("lastSeenAt")?.toDate()?.time ?: 0L
                    )
                } ?: emptyList()
                trySend(traders)
            }
        awaitClose { reg.remove() }
    }

    fun observeRoomMessages(roomId: String, limitCount: Long = PAGE_SIZE): Flow<List<ChatMessage>> = callbackFlow {
        val reg = firestore.collection("chatRooms").document(roomId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limitCount)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "Messages listener error for $roomId: ${err.message}")
                    return@addSnapshotListener
                }
                val msgs = snap?.documents?.mapNotNull { parseMessage(roomId, it) }?.reversed() ?: emptyList()
                trySend(msgs)
            }
        awaitClose { reg.remove() }
    }

    suspend fun sendMessage(
        roomId: String,
        senderId: String,
        senderName: String,
        text: String,
        replyToId: String = "",
        replyToSnippet: String = "",
        tradeCard: SharedTradeCard? = null,
        isOnline: Boolean = true
    ): Result<Unit> {
        val tradeJson = tradeCard?.let { encodeTradeCard(it) }.orEmpty()
        if (!isOnline) {
            pendingDao.enqueue(
                PendingChatEntity(
                    localId = UUID.randomUUID().toString(),
                    roomId = roomId,
                    text = text,
                    replyToId = replyToId,
                    replyToSnippet = replyToSnippet,
                    tradeCardJson = tradeJson,
                    createdAtMs = System.currentTimeMillis()
                )
            )
            return Result.success(Unit)
        }
        return runCatching {
            val initial = senderName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "X"
            val roomRef = firestore.collection("chatRooms").document(roomId)
            val msgRef = roomRef.collection("messages").document()
            val payload = mapOf(
                "senderId" to senderId,
                "senderName" to senderName.ifBlank { "Trader" }.take(80),
                "senderInitial" to initial,
                "text" to text,
                "replyToId" to replyToId,
                "replyToSnippet" to replyToSnippet.take(120),
                "tradeCardJson" to tradeJson,
                "reactions" to emptyMap<String, List<String>>(),
                "readBy" to listOf(senderId),
                "edited" to false,
                "deleted" to false,
                "createdAt" to Timestamp.now()
            )
            msgRef.set(payload).await()
            val preview = if (tradeCard != null) {
                "Shared ${tradeCard.side} ${tradeCard.quantity} ${tradeCard.symbol}"
            } else text.take(80)
            roomRef.set(
                mapOf("lastMessage" to preview, "lastMessageAt" to Timestamp.now()),
                SetOptions.merge()
            ).await()
            Unit
        }.onFailure { err ->
            Log.w(TAG, "Message send failed; queueing offline: ${err.message}")
            pendingDao.enqueue(
                PendingChatEntity(
                    localId = UUID.randomUUID().toString(),
                    roomId = roomId,
                    text = text,
                    replyToId = replyToId,
                    replyToSnippet = replyToSnippet,
                    tradeCardJson = tradeJson,
                    createdAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun flushPendingQueue(senderId: String, senderName: String): Int {
        val pending = pendingDao.getAllPending()
        var flushed = 0
        for (item in pending) {
            val card = item.tradeCardJson.takeIf { it.isNotBlank() }?.let { decodeTradeCard(it) }
            val res = sendMessage(
                roomId = item.roomId,
                senderId = senderId,
                senderName = senderName,
                text = item.text,
                replyToId = item.replyToId,
                replyToSnippet = item.replyToSnippet,
                tradeCard = card,
                isOnline = true
            )
            if (res.isSuccess) {
                pendingDao.remove(item.localId)
                flushed++
            }
        }
        return flushed
    }

    suspend fun getPendingForRoom(roomId: String, senderId: String, senderName: String): List<ChatMessage> {
        val initial = senderName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "X"
        return pendingDao.getPendingForRoom(roomId).map { p ->
            ChatMessage(
                id = p.localId,
                roomId = p.roomId,
                senderId = senderId,
                senderName = senderName,
                senderInitial = initial,
                text = p.text,
                replyToId = p.replyToId,
                replyToSnippet = p.replyToSnippet,
                tradeCard = p.tradeCardJson.takeIf { it.isNotBlank() }?.let { decodeTradeCard(it) },
                pendingOffline = true,
                createdAtMs = p.createdAtMs
            )
        }
    }

    suspend fun editMessage(roomId: String, messageId: String, newText: String) {
        runCatching {
            firestore.collection("chatRooms").document(roomId)
                .collection("messages").document(messageId)
                .update(mapOf("text" to newText, "edited" to true))
                .await()
        }.onFailure { Log.w(TAG, "Edit message failed: ${it.message}") }
    }

    suspend fun deleteMessage(roomId: String, messageId: String) {
        runCatching {
            firestore.collection("chatRooms").document(roomId)
                .collection("messages").document(messageId)
                .update(mapOf("text" to "This message was deleted", "deleted" to true))
                .await()
        }.onFailure { Log.w(TAG, "Delete message failed: ${it.message}") }
    }

    suspend fun toggleReaction(roomId: String, message: ChatMessage, emoji: String, uid: String) {
        runCatching {
            val updated = message.reactions.toMutableMap()
            val currentList = updated[emoji]?.toMutableList() ?: mutableListOf()
            if (uid in currentList) currentList.remove(uid) else currentList.add(uid)
            if (currentList.isEmpty()) updated.remove(emoji) else updated[emoji] = currentList
            firestore.collection("chatRooms").document(roomId)
                .collection("messages").document(message.id)
                .update("reactions", updated)
                .await()
        }.onFailure { Log.w(TAG, "Reaction update failed: ${it.message}") }
    }

    suspend fun markMessagesRead(roomId: String, messages: List<ChatMessage>, uid: String) {
        val unread = messages.filter { it.senderId != uid && uid !in it.readBy && !it.pendingOffline }.takeLast(10)
        for (msg in unread) {
            runCatching {
                firestore.collection("chatRooms").document(roomId)
                    .collection("messages").document(msg.id)
                    .update("readBy", FieldValue.arrayUnion(uid))
                    .await()
            }
        }
    }

    suspend fun setTyping(roomId: String, displayName: String, isTyping: Boolean) {
        runCatching {
            val safeKey = displayName.replace(".", "").replace("/", "").take(30).ifBlank { "Trader" }
            val ref = firestore.collection("chatRooms").document(roomId)
            val update = if (isTyping) {
                mapOf("typingUsers.$safeKey" to System.currentTimeMillis())
            } else {
                mapOf("typingUsers.$safeKey" to FieldValue.delete())
            }
            ref.update(update).await()
        }
    }

    suspend fun reportMessage(
        reporterId: String,
        reportedUserId: String,
        roomId: String,
        messageId: String,
        reason: String
    ): Result<Unit> = runCatching {
        firestore.collection("chatReports").document().set(
            mapOf(
                "reporterId" to reporterId,
                "reportedUserId" to reportedUserId,
                "roomId" to roomId,
                "messageId" to messageId,
                "reason" to reason.take(500),
                "createdAt" to Timestamp.now()
            )
        ).await()
    }

    private fun parseRoom(doc: DocumentSnapshot): ChatRoom? {
        val roomId = doc.getString("roomId") ?: doc.id
        val name = doc.getString("name") ?: return null
        val typingRaw = doc.get("typingUsers") as? Map<*, *>
        val typingMap = typingRaw?.entries?.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val ts = (v as? Number)?.toLong() ?: return@mapNotNull null
            key to ts
        }?.toMap() ?: emptyMap()

        return ChatRoom(
            roomId = roomId,
            name = name,
            type = ChatRoomType.fromWire(doc.getString("type")),
            symbol = doc.getString("symbol").orEmpty(),
            participants = (doc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            lastMessage = doc.getString("lastMessage").orEmpty(),
            lastMessageAtMs = doc.getTimestamp("lastMessageAt")?.toDate()?.time ?: 0L,
            typingUsers = typingMap
        )
    }

    private fun parseMessage(roomId: String, doc: DocumentSnapshot): ChatMessage? {
        val senderId = doc.getString("senderId") ?: return null
        val reactionsRaw = doc.get("reactions") as? Map<*, *>
        val reactions = reactionsRaw?.entries?.mapNotNull { (k, v) ->
            val emoji = k as? String ?: return@mapNotNull null
            val users = (v as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            emoji to users
        }?.toMap() ?: emptyMap()

        val tradeJson = doc.getString("tradeCardJson").orEmpty()
        return ChatMessage(
            id = doc.id,
            roomId = roomId,
            senderId = senderId,
            senderName = doc.getString("senderName") ?: "Trader",
            senderInitial = doc.getString("senderInitial") ?: "X",
            text = doc.getString("text").orEmpty(),
            replyToId = doc.getString("replyToId").orEmpty(),
            replyToSnippet = doc.getString("replyToSnippet").orEmpty(),
            tradeCard = tradeJson.takeIf { it.isNotBlank() }?.let { decodeTradeCard(it) },
            reactions = reactions,
            readBy = (doc.get("readBy") as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            edited = doc.getBoolean("edited") ?: false,
            deleted = doc.getBoolean("deleted") ?: false,
            createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
        )
    }

    private fun encodeTradeCard(card: SharedTradeCard): String = JSONObject().apply {
        put("symbol", card.symbol)
        put("side", card.side)
        put("quantity", card.quantity)
        put("price", card.price)
        put("productType", card.productType)
    }.toString()

    private fun decodeTradeCard(raw: String): SharedTradeCard? = runCatching {
        val obj = JSONObject(raw)
        SharedTradeCard(
            symbol = obj.getString("symbol"),
            side = obj.getString("side"),
            quantity = obj.getInt("quantity"),
            price = obj.getDouble("price"),
            productType = obj.optString("productType", "Delivery")
        )
    }.getOrNull()
}
