package org.gaziz.birgram.feature.chatlist.data

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.gaziz.birgram.core.telegram.api.model.chat.ChatListType
import org.gaziz.birgram.core.telegram.api.model.message.Message
import org.gaziz.birgram.core.telegram.api.model.message.MessageContent
import org.gaziz.birgram.core.telegram.api.model.message.MessageSender
import org.gaziz.birgram.core.telegram.ui.model.AvatarUiState
import org.gaziz.birgram.core.telegram.zenora.ZenoraApiClient
import org.gaziz.birgram.feature.chatlist.domain.mapper.formatChatTime
import org.gaziz.birgram.feature.chatlist.domain.model.ChatListItem
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZenoraRoomsRepository @Inject constructor(
    private val apiClient: ZenoraApiClient
) {
    private data class RoomEntry(
        val item: ChatListItem,
        val archived: Boolean,
        val pinned: Boolean,
        val pinOrder: Int,
        val sortTime: Long
    )

    private val refreshMutex = Mutex()
    private val mutableMainChats = MutableStateFlow<List<ChatListItem>>(emptyList())
    private val mutableArchiveChats = MutableStateFlow<List<ChatListItem>>(emptyList())

    val mainChats: StateFlow<List<ChatListItem>> = mutableMainChats
    val archiveChats: StateFlow<List<ChatListItem>> = mutableArchiveChats

    fun observe(type: ChatListType): StateFlow<List<ChatListItem>> =
        if (type == ChatListType.Archive) archiveChats else mainChats

    suspend fun refresh() {
        refreshMutex.withLock {
            val response = apiClient.getRooms()
            val meId = response.optJSONObject("me")?.optLong("id") ?: 0L
            val entries = mutableListOf<RoomEntry>()
            appendRooms(entries, response.optJSONArray("rooms"), meId)
            appendRooms(entries, response.optJSONArray("dm_rooms"), meId)

            val sorted = entries.sortedWith(
                compareByDescending<RoomEntry> { it.pinned }
                    .thenBy { if (it.pinned) it.pinOrder else Int.MAX_VALUE }
                    .thenByDescending { it.sortTime }
            )
            mutableMainChats.value = sorted.filterNot { it.archived }.map { it.item }
            mutableArchiveChats.value = sorted.filter { it.archived }.map { it.item }
        }
    }

    fun clear() {
        mutableMainChats.value = emptyList()
        mutableArchiveChats.value = emptyList()
    }

    private fun appendRooms(target: MutableList<RoomEntry>, rooms: JSONArray?, meId: Long) {
        if (rooms == null) return
        for (index in 0 until rooms.length()) {
            val room = rooms.optJSONObject(index) ?: continue
            val roomId = room.optLong("id")
            if (roomId <= 0L) continue
            val title = room.optString("name").ifBlank {
                room.optString("other_username").ifBlank { " " }
            }
            val type = room.optString("type")
            val time = parseDate(room.optString("last_message_time"))
            val messageId = room.optLong("last_message_id")
            val senderId = room.optLong("last_message_sender_user_id")
            val senderName = room.optString("last_message_sender_display_name")
            val isOutgoing = senderId > 0L && senderId == meId || senderName == "شما"
            val content = previewText(room)
            val sender = when {
                senderId > 0L -> MessageSender.User(senderId)
                room.optLong("last_message_sender_room_id") > 0L ->
                    MessageSender.Chat(room.optLong("last_message_sender_room_id"))
                else -> MessageSender.Chat(roomId)
            }
            val lastMessage = if (messageId > 0L) {
                Message(
                    id = messageId,
                    content = MessageContent.Text(content),
                    date = time,
                    isOutgoing = isOutgoing,
                    chatId = roomId,
                    sender = sender,
                    sendingState = null,
                    forwardInfo = null,
                    replyTo = null
                )
            } else {
                null
            }

            val avatarUrl = room.optString("avatar_url").trim()
            val avatar = if (avatarUrl.isNotEmpty()) {
                AvatarUiState.Photo(resolveAvatarUrl(avatarUrl))
            } else {
                AvatarUiState.PlaceHolder(
                    text = title.firstOrNull()?.uppercase() ?: " ",
                    color = placeholderColor(title)
                )
            }

            val showSender = type == "group" || type == "channel"
            val displaySender = senderName.takeIf {
                showSender && it.isNotBlank() && it != "شما"
            }
            val unreadCount = room.optInt("unread_count")
            val item = ChatListItem(
                id = roomId,
                title = title,
                lastMessage = lastMessage,
                draftMessage = null,
                unreadCount = unreadCount,
                mentionCount = room.optInt("unread_mentions") + room.optInt("unread_replies"),
                reactionCount = room.optInt("unread_reaction_mentions"),
                isDeleted = room.optInt("other_is_deleted") == 1,
                lastMsgDate = time.formatChatTime(),
                avatar = avatar,
                isDraftMsg = false,
                isOnline = room.optInt("is_online") == 1,
                messageSender = displaySender
            )
            target += RoomEntry(
                item = item,
                archived = room.optInt("is_archived") == 1,
                pinned = room.optInt("is_pinned") == 1,
                pinOrder = room.optInt("pin_order", Int.MAX_VALUE),
                sortTime = time.atZone(ZoneId.systemDefault()).toEpochSecond()
            )
        }
    }

    private fun previewText(room: JSONObject): String {
        val body = room.optString("last_message_body")
        if (body.isNotBlank()) return body
        return when (room.optString("last_message_media_kind").lowercase()) {
            "photo", "image" -> "Photo"
            "video" -> "Video"
            "voice" -> "Voice message"
            "music", "audio" -> "Music"
            "video_note" -> "Video message"
            "gif" -> "GIF"
            "sticker" -> "Sticker"
            "document", "file" -> "File"
            else -> ""
        }
    }

    private fun parseDate(value: String): LocalDateTime {
        if (value.isBlank()) return LocalDateTime.now()
        return try {
            LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        } catch (_: Exception) {
            try {
                LocalDateTime.parse(value)
            } catch (_: Exception) {
                try {
                    Instant.parse(value).atZone(ZoneId.systemDefault()).toLocalDateTime()
                } catch (_: Exception) {
                    LocalDateTime.now()
                }
            }
        }
    }

    private fun resolveAvatarUrl(value: String): String {
        if (value.startsWith("https://", true) || value.startsWith("http://", true)) return value
        return when {
            value.startsWith("/") -> "https://miladalizadw.ir$value"
            else -> "https://miladalizadw.ir/telegram/$value"
        }
    }

    private fun placeholderColor(title: String): Color {
        val palette = listOf(
            Color(0xFF527DA3),
            Color(0xFF6D79A8),
            Color(0xFF8A6E9E),
            Color(0xFF9A765A),
            Color(0xFF548B82),
            Color(0xFF8A8054)
        )
        return palette[(title.hashCode().toLong().and(0x7FFFFFFF) % palette.size).toInt()]
    }
}
