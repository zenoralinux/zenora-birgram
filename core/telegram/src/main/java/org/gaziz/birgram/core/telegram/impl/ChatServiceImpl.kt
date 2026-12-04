package org.gaziz.birgram.core.telegram.impl

import kotlinx.coroutines.CoroutineScope\nimport kotlinx.coroutines.Job\nimport kotlinx.coroutines.delay\nimport kotlinx.coroutines.isActive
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
    private val _chats = MutableStateFlow<Map<Long, Chat>>(emptyMap())\n    private var pollingJob: Job? = null\n    @Volatile private var hasLoadedSnapshot = false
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
                    // Replace only after a complete successful snapshot; transient
                    // network errors must not blank the visible list.
                    _chats.value = mapped
                    hasLoadedSnapshot = true
                } catch (error: Throwable) {
                    if (!hasLoadedSnapshot) {
                        onError(ResponseData.Error(503, error.message ?: "دریافت فهرست گفتگوها ناموفق بود."))
                        return@launch
                    }
                }
                delay(4000)
            }
        }
    }

