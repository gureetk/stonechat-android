/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.actions

import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * M8b: what the long-press sheet and the swipe do to a chat. Each call is the one Element's room list or room details
 * makes (features/home/impl `RoomListPresenter`, features/roomdetails/impl `RoomDetailsPresenter`), without analytics.
 * Element's `DefaultMarkRoomAsRead` lives in features/preferences/impl, which the inbox may not depend on, so its three
 * steps are written again in [markAsRead].
 */
@Inject
class InboxRoomActions(
    private val client: MatrixClient,
    private val notificationCleaner: NotificationCleaner,
    private val sessionPreferencesStore: SessionPreferencesStore,
    private val dispatchers: CoroutineDispatchers,
) {
    /**
     * Element's `DefaultMarkRoomAsRead`: clears the room's notifications, clears the unread flag, then sends a read
     * receipt, public or private as the user's setting says.
     */
    suspend fun markAsRead(roomId: RoomId): Result<Unit> = withContext(dispatchers.io) {
        notificationCleaner.clearMessagesForRoom(client.sessionId, roomId)
        val room = client.getRoom(roomId) ?: return@withContext roomNotFound(roomId)
        room.use {
            it.setUnreadFlag(isUnread = false)
            val receiptType = if (sessionPreferencesStore.isSendPublicReadReceiptsEnabled().first()) {
                ReceiptType.READ
            } else {
                ReceiptType.READ_PRIVATE
            }
            it.markAsRead(receiptType)
        }
    }

    /** Element's `RoomListPresenter.markAsUnread`. */
    suspend fun markAsUnread(roomId: RoomId): Result<Unit> = withContext(dispatchers.io) {
        val room = client.getRoom(roomId) ?: return@withContext roomNotFound(roomId)
        room.use { it.setUnreadFlag(isUnread = true) }
    }

    /** Element's `RoomListPresenter.setRoomIsFavorite`. */
    suspend fun setFavourite(roomId: RoomId, isFavourite: Boolean): Result<Unit> = withContext(dispatchers.io) {
        val room = client.getRoom(roomId) ?: return@withContext roomNotFound(roomId)
        room.use { it.setIsFavorite(isFavourite) }
    }

    /** Element's room details: mute is one call. */
    suspend fun mute(roomId: RoomId): Result<Unit> = withContext(dispatchers.io) {
        client.notificationSettingsService.muteRoom(roomId)
    }

    /**
     * Element's room details: unmuting restores the default mode, which depends on whether the room is encrypted and
     * whether it is a direct chat. Both are read from the room's info, as `RoomDetailsPresenter` does.
     */
    suspend fun unmute(roomId: RoomId): Result<Unit> = withContext(dispatchers.io) {
        val room = client.getRoom(roomId) ?: return@withContext roomNotFound(roomId)
        val info = room.use { it.roomInfoFlow.value }
        client.notificationSettingsService.unmuteRoom(roomId, isEncrypted = info.isEncrypted == true, isOneToOne = info.isDm)
    }

    private fun roomNotFound(roomId: RoomId): Result<Unit> = Result.failure(IllegalStateException("Room $roomId not found"))
}
