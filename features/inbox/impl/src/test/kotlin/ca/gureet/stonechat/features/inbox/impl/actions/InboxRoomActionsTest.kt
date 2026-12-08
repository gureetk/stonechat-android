/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.actions

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** M8b: the sheet's and the swipe's calls on the room, as Element makes them. */
class InboxRoomActionsTest {
    @Test
    fun `mark as read clears the notifications, then the unread flag, then sends a public receipt`() = runTest {
        val steps = mutableListOf<String>()
        lateinit var room: FakeBaseRoom
        room = FakeBaseRoom(
            markAsReadResult = { type ->
                // The unread flag is cleared before the receipt goes.
                steps += "flag ${room.setUnreadFlagCalls}"
                steps += "receipt $type"
                Result.success(Unit)
            },
        )
        val cleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = { sessionId, roomId -> steps += "clear $sessionId $roomId" })
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
        val result = createActions(client, cleaner = cleaner).markAsRead(A_ROOM_ID)
        assertThat(result.isSuccess).isTrue()
        assertThat(steps).containsExactly("clear $A_SESSION_ID $A_ROOM_ID", "flag [false]", "receipt ${ReceiptType.READ}").inOrder()
    }

    @Test
    fun `mark as read sends a private receipt when public receipts are off`() = runTest {
        val receipts = mutableListOf<ReceiptType>()
        val room = FakeBaseRoom(markAsReadResult = { receipts += it; Result.success(Unit) })
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
        createActions(client, publicReceipts = false).markAsRead(A_ROOM_ID)
        assertThat(receipts).containsExactly(ReceiptType.READ_PRIVATE)
    }

    @Test
    fun `mark as read of a room that is not found fails, after clearing its notifications`() = runTest {
        var cleared = 0
        val cleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = { _, _ -> cleared++ })
        val result = createActions(FakeMatrixClient(), cleaner = cleaner).markAsRead(A_ROOM_ID)
        assertThat(result.isFailure).isTrue()
        assertThat(cleared).isEqualTo(1)
    }

    @Test
    fun `mark as unread sets the unread flag`() = runTest {
        val room = FakeBaseRoom()
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
        assertThat(createActions(client).markAsUnread(A_ROOM_ID).isSuccess).isTrue()
        assertThat(room.setUnreadFlagCalls).containsExactly(true)
    }

    @Test
    fun `favourite sets and clears the tag, and passes a failure on`() = runTest {
        val calls = mutableListOf<Boolean>()
        val room = FakeBaseRoom(setIsFavoriteResult = { calls += it; if (it) Result.success(Unit) else Result.failure(IllegalStateException("x")) })
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
        val actions = createActions(client)
        assertThat(actions.setFavourite(A_ROOM_ID, isFavourite = true).isSuccess).isTrue()
        assertThat(actions.setFavourite(A_ROOM_ID, isFavourite = false).isFailure).isTrue()
        assertThat(calls).containsExactly(true, false).inOrder()
    }

    @Test
    fun `mute mutes the room with one call`() = runTest {
        val muteCalls = mutableListOf<RoomId>()
        val service = object : NotificationSettingsService by FakeNotificationSettingsService() {
            override suspend fun muteRoom(roomId: RoomId): Result<Unit> {
                muteCalls += roomId
                return Result.success(Unit)
            }
        }
        val client = FakeMatrixClient(notificationSettingsService = service)
        assertThat(createActions(client).mute(A_ROOM_ID).isSuccess).isTrue()
        assertThat(muteCalls).containsExactly(A_ROOM_ID)
    }

    @Test
    fun `unmute passes the room's own encryption and direct flags`() = runTest {
        val unmuteCalls = mutableListOf<Triple<RoomId, Boolean, Boolean>>()
        val service = object : NotificationSettingsService by FakeNotificationSettingsService() {
            override suspend fun unmuteRoom(roomId: RoomId, isEncrypted: Boolean, isOneToOne: Boolean): Result<Unit> {
                unmuteCalls += Triple(roomId, isEncrypted, isOneToOne)
                return Result.success(Unit)
            }
        }
        val dm = FakeBaseRoom(initialRoomInfo = aRoomInfo(isEncrypted = true, isDirect = true, isDm = true))
        val group = FakeBaseRoom(roomId = OTHER_ROOM_ID, initialRoomInfo = aRoomInfo(id = OTHER_ROOM_ID, isEncrypted = false, isDm = false))
        val client = FakeMatrixClient(notificationSettingsService = service).apply {
            givenGetRoomResult(A_ROOM_ID, dm)
            givenGetRoomResult(OTHER_ROOM_ID, group)
        }
        val actions = createActions(client)
        actions.unmute(A_ROOM_ID)
        actions.unmute(OTHER_ROOM_ID)
        assertThat(unmuteCalls).containsExactly(Triple(A_ROOM_ID, true, true), Triple(OTHER_ROOM_ID, false, false)).inOrder()
        // A room that is not found is not unmuted.
        assertThat(actions.unmute(RoomId("!gone:example.org")).isFailure).isTrue()
        assertThat(unmuteCalls).hasSize(2)
    }

    private fun TestScope.createActions(
        client: FakeMatrixClient,
        cleaner: FakeNotificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = { _, _ -> }),
        publicReceipts: Boolean = true,
    ) = InboxRoomActions(
        client = client,
        notificationCleaner = cleaner,
        sessionPreferencesStore = InMemorySessionPreferencesStore(isSendPublicReadReceiptsEnabled = publicReceipts),
        dispatchers = testCoroutineDispatchers(),
    )
}

private val OTHER_ROOM_ID = RoomId("!other:example.org")
