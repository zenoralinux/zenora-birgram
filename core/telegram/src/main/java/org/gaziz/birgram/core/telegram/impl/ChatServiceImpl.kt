package org.gaziz.birgram.core.telegram.impl

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
import org.gaziz.birgram.core.telegram.api.model.media.FileData
import org.gaziz.birgram.core.telegram.api.model.media.ProfilePhoto
import org.gaziz.birgram.core.telegram.api.model.message.Message
import org.gaziz.birgram.core.telegram.api.model.message.MessageContent
import org.gaziz.birgram.core.telegram.api.model.message.MessageSender
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.inject.Inject

class ChatServiceImpl @Inject constructor(
    private val api: ZenoraApiClient
) : ChatService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _accentColors = MutableStateFlow<Map<Int, AccentColor>>(emptyMap())
    override val accentColors: StateFlow<Map<Int, AccentColor>> = _accentColors.asStateFlow()
    private val _chats = MutableStateFlow<Map<Long, Chat>>(emptyMap())
    override val chats: StateFlow<Map<Long, Chat>> = _chats.asStateFlow()
    private var pollingJob: Job? = null
    @Volatile private var hasLoadedSnapshot = false

    override fun updateAccentColors(updFun: (Map<Int, AccentColor>) -> Map<Int, AccentColor>) {
        _accentColors.update(updFun)
    }

    override fun updateChats(updFun: (Map<Long, Chat>) -> Map<Long, Chat>) {
        _chats.update(updFun)
    }

    override fun openChat(chatId: Long, onOK: () -> Unit) {
        // Phase 1 connects authentication and the complete chat list only.
        onOK()
    }

    override fun closeChat(chatId: Long) = Unit

    @Synchronized
    override fun loadChats(
        limit: Int,
        listType: ChatListType,
        onError: (ResponseData.Error) -> Unit
    ) {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                try {
                    val response = api.rooms()
                    val mapped = LinkedHashMap<Long, Chat>()
                    appendRooms(response.optJSONArray("rooms"), ChatListType.Main, mapped)
                    appendRooms(response.optJSONArray("rooms"), ChatListType.Archive, mapped)
                    appendRooms(response.optJSONArray("dm_rooms"), ChatListType.Main, mapped)
                    appendRooms(response.optJSONArray("dm_rooms"), ChatListType.Archive, mapped)
                    // Commit only a complete successful snapshot. Keep the last
                    // good list visible if the network becomes temporarily unavailable.
                    _chats.value = mapped
                    hasLoadedSnapshot = true
                } catch (error: Throwable) {
                    if (!hasLoadedSnapshot) {
                        onError(
                            ResponseData.Error(
                                503,
                                error.message ?: "دریافت فهرست گفتگوها ناموفق بود."
                            )
                        )
                        return@launch
                    }
                }
                delay(4000)
            }
        }
    }

    override fun searchChatsLocal(query: String, limit: Int, onChats: (Map<Long, Chat>) -> Unit) {
        val normalized = query.trim()
        onChats(
            if (normalized.isEmpty()) emptyMap()
            else chats.value.filterValues { it.title.contains(normalized, ignoreCase = true) }
                .entries.take(limit).associate { it.toPair() }
        )
    }

    private fun appendRooms(
        array: JSONArray?,
        requestedList: ChatListType,
        output: MutableMap<Long, Chat>
    ) {
        if (array == null) return
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val isDm = item.has("other_user_id") || item.optString("type") == "saved"
            val rawId = if (isDm) {
                item.optLong("other_user_id", item.optLong("id"))
            } else {
                item.optLong("id")
            }
            if (rawId == 0L) continue

            // Separate the private-chat ID namespace from positive room IDs.
            val chatId = if (isDm) Long.MIN_VALUE + kotlin.math.abs(rawId) else rawId
            val archived = item.optInt("is_archived", 0) == 1
            if ((requestedList == ChatListType.Archive) != archived) continue

            val title = if (isDm) {
                firstNonBlank(item, "contact_name", "display_name", "other_username", "username", "name")
            } else {
                firstNonBlank(item, "name", "title")
            }
            val roomType = item.optString("type")
            val chatType = when {
                isDm -> ChatType.Private(rawId)
                roomType.equals("channel", true) -> ChatType.SuperGroup(rawId, true)
                roomType.equals("group", true) -> ChatType.SuperGroup(rawId, false)
                else -> ChatType.Other
            }

            val preview = firstNonBlank(item, "last_message_body").ifBlank {
                when (item.optString("last_message_media_kind")) {
                    "photo" -> "Photo"
                    "video" -> "Video"
                    "voice" -> "Voice message"
                    "music" -> "Audio"
                    "sticker" -> "Sticker"
                    "gif" -> "GIF"
                    "document" -> "File"
                    else -> ""
                }
            }
            val lastMessage = preview.takeIf(String::isNotBlank)?.let {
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
            val order = parseDate(item.optString("last_message_time"))
                .toEpochSecond(ZoneOffset.UTC) * 1000L
            val avatarUrl = firstNonBlank(item, "avatar_url")
            val profilePhoto = avatarUrl.takeIf(String::isNotBlank)?.let {
                ProfilePhoto(
                    miniThumbnail = null,
                    small = FileData(id = 0, path = it, canDownload = false, size = 0L)
                )
            }
            output[chatId] = Chat(
                id = chatId,
                title = title.ifBlank { " " },
                type = chatType,
                photo = profilePhoto,
                lastMessage = lastMessage,
                draftMessage = null,
                positions = listOf(
                    ChatPosition(
                        listType = requestedList,
                        order = order,
                        isPinned = item.optInt("is_pinned", 0) == 1
                    )
                ),
                unreadCount = item.optInt("unread_count", 0).coerceAtLeast(0),
                mentionCount = 0,
                reactionCount = 0,
                permissions = ChatPermissions(true),
                accentColorId = 0,
                lastMessageSenderName = firstNonBlank(item, "last_message_sender_display_name")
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
        LocalDateTime.parse(value.trim().replace(' ', 'T'))
    } catch (_: Throwable) {
        LocalDateTime.now()
    }
}
