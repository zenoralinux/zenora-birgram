package org.gaziz.birgram.feature.chatlist.domain.usecase

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.gaziz.birgram.core.telegram.api.model.chat.ChatListType
import org.gaziz.birgram.feature.chatlist.data.ZenoraRoomsRepository
import javax.inject.Inject

class LoadChatList @Inject constructor(
    private val roomsRepository: ZenoraRoomsRepository
) {
    companion object {
        private const val TAG = "BirGram-Zenora"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    operator fun invoke(type: ChatListType) {
        scope.launch {
            try {
                roomsRepository.refresh()
            } catch (error: Exception) {
                Log.w(TAG, "Unable to load ZenoraChat rooms", error)
            }
        }
    }
}
