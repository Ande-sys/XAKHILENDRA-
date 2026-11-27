package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.ChatRepository
import com.example.domain.ChatModeration
import com.example.model.ChatMessage
import com.example.model.ChatRoom
import com.example.model.PublicTraderProfile
import com.example.model.SharedTradeCard
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiState(
    val rooms: List<ChatRoom> = emptyList(),
    val onlineTraders: List<PublicTraderProfile> = emptyList(),
    val activeRoomId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val messagePageLimit: Long = ChatRepository.PAGE_SIZE,
    val replyingTo: ChatMessage? = null,
    val editingMessage: ChatMessage? = null,
    val unreadBadgeCount: Int = 0,
    val moderationBanner: String? = null,
    val statusMessage: String? = null
) {
    val activeRoom: ChatRoom?
        get() = activeRoomId?.let { id -> rooms.firstOrNull { it.roomId == id } }
}

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = ChatRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var currentUid: String? = null
    private var currentName: String = "Trader"
    private var roomsJob: Job? = null
    private var tradersJob: Job? = null
    private var messagesJob: Job? = null
    private var typingClearJob: Job? = null
    private val lastSeenRoomTs = HashMap<String, Long>()

    fun bindUser(uid: String, displayName: String) {
        if (currentUid == uid) return
        currentUid = uid
        currentName = displayName

        viewModelScope.launch {
            repo.ensureGlobalRoomExists()
            repo.flushPendingQueue(uid, displayName)
        }

        roomsJob?.cancel()
        roomsJob = viewModelScope.launch {
            combine(repo.observePublicRooms(), repo.observeDmRooms(uid)) { pub, dms ->
                (pub + dms).distinctBy { it.roomId }.sortedByDescending { it.lastMessageAtMs }
            }.collect { combined ->
                var totalUnread = 0
                val enriched = combined.map { room ->
                    val lastSeen = lastSeenRoomTs[room.roomId] ?: room.lastMessageAtMs
                    val unread = if (room.roomId != _uiState.value.activeRoomId && room.lastMessageAtMs > lastSeen) 1 else 0
                    totalUnread += unread
                    room.copy(unreadCount = unread)
                }
                _uiState.update { it.copy(rooms = enriched, unreadBadgeCount = totalUnread) }
            }
        }

        tradersJob?.cancel()
        tradersJob = viewModelScope.launch {
            repo.observeOnlineTraders().collect { list ->
                _uiState.update { it.copy(onlineTraders = list.filter { t -> t.uid != uid }) }
            }
        }
    }

    fun unbindUser() {
        currentUid = null
        roomsJob?.cancel()
        tradersJob?.cancel()
        messagesJob?.cancel()
    }

    fun openRoom(roomId: String) {
        lastSeenRoomTs[roomId] = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                activeRoomId = roomId,
                messagePageLimit = ChatRepository.PAGE_SIZE,
                replyingTo = null,
                editingMessage = null,
                moderationBanner = null
            )
        }
        subscribeToMessages(roomId, ChatRepository.PAGE_SIZE)
    }

    fun openStockRoom(symbol: String) {
        viewModelScope.launch {
            val roomId = repo.ensureStockRoom(symbol)
            openRoom(roomId)
        }
    }

    fun startDirectMessage(other: PublicTraderProfile) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            val roomId = repo.ensureDmRoom(uid, currentName, other)
            openRoom(roomId)
        }
    }

    fun closeActiveRoom() {
        val active = _uiState.value.activeRoomId
        if (active != null) {
            lastSeenRoomTs[active] = System.currentTimeMillis()
            viewModelScope.launch { repo.setTyping(active, currentName, false) }
        }
        messagesJob?.cancel()
        _uiState.update {
            it.copy(activeRoomId = null, replyingTo = null, editingMessage = null, moderationBanner = null)
        }
    }

    fun loadMoreHistory() {
        val roomId = _uiState.value.activeRoomId ?: return
        val nextLimit = _uiState.value.messagePageLimit + ChatRepository.PAGE_SIZE
        _uiState.update { it.copy(messagePageLimit = nextLimit) }
        subscribeToMessages(roomId, nextLimit)
    }

    private fun subscribeToMessages(roomId: String, limit: Long) {
        val uid = currentUid ?: return
        messagesJob?.cancel()
        messagesJob = viewModelScope.launch {
            repo.observeRoomMessages(roomId, limit).collect { cloudMsgs ->
                val pending = repo.getPendingForRoom(roomId, uid, currentName)
                val merged = (cloudMsgs + pending).sortedBy { it.createdAtMs }
                _uiState.update { it.copy(messages = merged) }
                lastSeenRoomTs[roomId] = System.currentTimeMillis()
                repo.markMessagesRead(roomId, cloudMsgs, uid)
            }
        }
    }

    fun onInputTyping(roomId: String) {
        typingClearJob?.cancel()
        typingClearJob = viewModelScope.launch {
            repo.setTyping(roomId, currentName, true)
            delay(3500L)
            repo.setTyping(roomId, currentName, false)
        }
    }

    fun sendTextMessage(rawText: String, isOnline: Boolean) {
        val uid = currentUid ?: return
        val roomId = _uiState.value.activeRoomId ?: return

        val editing = _uiState.value.editingMessage
        if (editing != null) {
            val clean = ChatModeration.sanitizeInput(rawText)
            if (clean.isBlank()) return
            viewModelScope.launch {
                repo.editMessage(roomId, editing.id, clean)
                _uiState.update { it.copy(editingMessage = null, statusMessage = "Message updated") }
            }
            return
        }

        val mod = ChatModeration.evaluateMessage(rawText)
        if (!mod.allowed) {
            _uiState.update { it.copy(moderationBanner = mod.blockReason) }
            return
        }
        if (mod.warningBanner != null) {
            _uiState.update { it.copy(moderationBanner = mod.warningBanner) }
        }

        val reply = _uiState.value.replyingTo
        _uiState.update { it.copy(replyingTo = null) }
        viewModelScope.launch {
            repo.setTyping(roomId, currentName, false)
            repo.sendMessage(
                roomId = roomId,
                senderId = uid,
                senderName = currentName,
                text = mod.sanitizedText,
                replyToId = reply?.id.orEmpty(),
                replyToSnippet = reply?.let { "${it.senderName}: ${it.text.take(60)}" }.orEmpty(),
                tradeCard = null,
                isOnline = isOnline
            )
            if (!isOnline) {
                val pending = repo.getPendingForRoom(roomId, uid, currentName)
                _uiState.update { st ->
                    st.copy(
                        messages = (st.messages.filterNot { it.pendingOffline } + pending).sortedBy { it.createdAtMs },
                        statusMessage = "Queued offline — will send when reconnected"
                    )
                }
            }
        }
    }

    fun shareTradeCard(card: SharedTradeCard, isOnline: Boolean) {
        val uid = currentUid ?: return
        val roomId = _uiState.value.activeRoomId ?: ChatRepository.GLOBAL_ROOM_ID
        viewModelScope.launch {
            repo.ensureGlobalRoomExists()
            repo.sendMessage(
                roomId = roomId,
                senderId = uid,
                senderName = currentName,
                text = "Shared a paper trade on $${card.symbol} (Practice simulator)",
                tradeCard = card,
                isOnline = isOnline
            )
            _uiState.update { it.copy(statusMessage = "Trade card shared to chat") }
        }
    }

    fun flushOfflineQueueIfOnline(isOnline: Boolean) {
        val uid = currentUid ?: return
        if (!isOnline) return
        viewModelScope.launch {
            val count = repo.flushPendingQueue(uid, currentName)
            if (count > 0) {
                _uiState.update { it.copy(statusMessage = "Sent $count queued offline message(s)") }
            }
        }
    }

    fun toggleReaction(message: ChatMessage, emoji: String) {
        val uid = currentUid ?: return
        val roomId = _uiState.value.activeRoomId ?: return
        viewModelScope.launch {
            repo.toggleReaction(roomId, message, emoji, uid)
        }
    }

    fun deleteMessage(message: ChatMessage) {
        val roomId = _uiState.value.activeRoomId ?: return
        viewModelScope.launch {
            repo.deleteMessage(roomId, message.id)
            _uiState.update { it.copy(statusMessage = "Message deleted") }
        }
    }

    fun setReplyingTo(message: ChatMessage?) {
        _uiState.update { it.copy(replyingTo = message, editingMessage = null) }
    }

    fun setEditingMessage(message: ChatMessage?) {
        _uiState.update { it.copy(editingMessage = message, replyingTo = null) }
    }

    fun reportMessage(message: ChatMessage, reason: String) {
        val uid = currentUid ?: return
        viewModelScope.launch {
            repo.reportMessage(
                reporterId = uid,
                reportedUserId = message.senderId,
                roomId = message.roomId,
                messageId = message.id,
                reason = reason
            )
            _uiState.update { it.copy(statusMessage = "Message reported for moderation review") }
        }
    }

    fun clearStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearModerationBanner() {
        _uiState.update { it.copy(moderationBanner = null) }
    }
}
