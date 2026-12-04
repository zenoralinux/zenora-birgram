package org.gaziz.birgram.core.telegram.impl

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.gaziz.birgram.core.telegram.api.ChatService
import org.gaziz.birgram.core.telegram.api.model.AccentColor
import org.gaziz.birgram.core.telegram.api.model.ResponseData
import org.gaziz.birgram.core.telegram.api.model.chat.Chat
import org.gaziz.birgram.core.telegram.api.model.chat.ChatListType
import org.gaziz.birgram.core.telegram.api.model.chat.ChatPosition
import org.gaziz.birgram.core.telegram.api.model.chat.ChatPermissions
import org.gaziz.birgram.core.telegram.api.model.chat.ChatType
import org.gaziz.birgram.core.telegram.api.model.message.Message
import org.gaziz.birgram.core.telegram.api.model.message.MessageContent
import org.gaziz.birgram.core.telegram.api.model.message.MessageSender
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import javax.inject.Inject

class ChatServiceImpl @Inject constructor(
    private val api: ZenoraApiClient
) : ChatService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _accentColors = MutableStateFlow<Map<Int, AccentColor>>(emptyMap())
    override val accentColors: StateFlow<Map<Int, AccentColor>> = _accentColors.asStateFlow()
    private val _chats = MutableStateFlow<Map<Long, Chat>>(emptyMap())
    override val chats: StateFlow<Map<Long, Chat>> = _chats.asStateFlow()

    override fun updateAccentColors(updFun: (Map<Int, AccentColor>) -> Map<Int, AccentColor>) {
        _accentColors.update(updFun)
    }

    override fun updateChats(updFun: (Map<Long, Chat>) -> Map<Long, Chat>) {
        _chats.update(updFun)
    }

    override fun openChat(chatId: Long, onOK: () -> Unit) {
        // Conversation transport is intentionally outside phase 1.
        onOK()
    }

    override fun closeChat(chatId: Long) = Unit

    override fun loadChats(limit: Int, listType: ChatListType, onError: (ResponseData.Error) -> Unit) {
        scope.launch {
            try {
                val response = api.rooms()
                val mapped = LinkedHashMap<Long, Chat>()
                appendRooms(response.optJSONArray("rooms"), listType, mapped)
                appendRooms(response.optJSONArray("dm_rooms"), listType, mapped)
                _chats.value = mapped
            } catch (error: Throwable) {
                onError(ResponseData.Error(503, error.message ?: "دریافت فهرست گفتگوها ناموفق بود."))
            }
        }
    }

    override fun searchChatsLocal(query: String, limit: Int, onChats: (Map<Long, Chat>) -> Unit) {
        val normalized = query.trim()
        onChats(if (normalized.isEmpty()) emptyMap() else chats.value.filterValues {
            it.title.contains(normalized, ignoreCase = true)
        }.entries.take(limit).associate { it.toPair() })
    }

    private fun appendRooms(array: JSONArray?, requestedList: ChatListType, output: MutableMap<Long, Chat>) {
        if (array == null) return
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val isDm = item.has("other_user_id") || item.optString("type") == "saved"
            val rawId = if (isDm) item.optLong("other_user_id", item.optLong("id")) else item.optLong("id")
            if (rawId == 0L) continue
            val chatId = if (isDm) Long.MIN_VALUE + kotlin.math.abs(rawId) else rawId
            val archived = item.optInt("is_archived", 0) == 1
            if ((requestedList == ChatListType.Archive) != archived) continue
            val title = if (isDm) {
                firstNonBlank(item, "contact_name", "display_name", "other_username", "username", "name")
            } else firstNonBlank(item, "name", "title")
            val channel = item.optString("type").equals("channel", true)
            val group = item.optString("type").equals("group", true)
            val type = when {
                isDm -> ChatType.Private(rawId)
                channel -> ChatType.SuperGroup(rawId, true)
                group -> ChatType.SuperGroup(rawId, false)
                else -> ChatType.Other
            }
            val lastBody = firstNonBlank(item, "last_message_body")
            val lastMessage = lastBody.takeIf { it.isNotBlank() }?.let {
                val senderId = item.optLong("last_message_sender_user_id", 0L)
                Message(
                    id = item.optLong("last_message_id", 1L).coerceAtLeast(1L),
                    content = MessageContent.Text(it),
                    date = parseDate(item.optString("last_message_time")),
                    isOutgoing = false,
                    chatId = chatId,
                    sender = if (senderId > 0) MessageSender.User(senderId) else MessageSender.Chat(chatId),
                    sendingState = null,
                    forwardInfo = null,
                    replyTo = null
                )
            }
            val order = parseDate(item.optString("last_message_time")).toEpochSecond(java.time.ZoneOffset.UTC) * 1000L
            val position = ChatPosition(requestedList, order, item.optInt("is_pinned", 0) == 1)
            output[chatId] = Chat(
                id = chatId,
                title = title.ifBlank { " " },
                type = type,
                photo = null,
                lastMessage = lastMessage,
                draftMessage = null,
                positions = listOf(position),
                unreadCount = item.optInt("unread_count", 0).coerceAtLeast(0),
                mentionCount = 0,
                reactionCount = 0,
                permissions = ChatPermissions(true),
                accentColorId = 0
            )
        }
    }

    private fun firstNonBlank(item: JSONObject, vararg keys: String): String {
        keys.forEach { key ->
            val value = item.optString(key, "").takeUnless { it == "null" }?.trim().orEmpty()
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun parseDate(value: String): LocalDateTime = try {
        val normalized = value.trim().replace(' ', 'T')
        LocalDateTime.parse(normalized)
    } catch (_: Throwable) {
        LocalDateTime.now()
    }
}
