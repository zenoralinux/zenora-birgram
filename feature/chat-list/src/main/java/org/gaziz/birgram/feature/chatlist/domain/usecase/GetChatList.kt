package org.gaziz.birgram.feature.chatlist.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.gaziz.birgram.core.telegram.api.AuthService
import org.gaziz.birgram.core.telegram.api.model.auth.AuthState
import org.gaziz.birgram.core.telegram.api.model.chat.ChatListType
import org.gaziz.birgram.feature.chatlist.data.ZenoraRoomsRepository
import org.gaziz.birgram.feature.chatlist.domain.model.ChatListItem
import javax.inject.Inject

class GetChatList @Inject constructor(
    private val roomsRepository: ZenoraRoomsRepository,
    private val authService: AuthService
) {
    operator fun invoke(type: ChatListType): Flow<List<ChatListItem>> {
        return combine(
            roomsRepository.observe(type),
            authService.authState
        ) { chats, authState ->
            if (authState == AuthState.Ready) chats else emptyList()
        }
    }
}
