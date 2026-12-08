/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.anInboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.model.InviteSender
import kotlinx.collections.immutable.toImmutableList
import org.junit.Test

class InboxHideRulesTest {
    private val bot = UserId("@whatsappbot:example.org")
    private val friend = UserId("@friend:example.org")
    private val bots = setOf(bot)

    private fun row(
        id: Int,
        kind: InboxRowKind = InboxRowKind.CHAT,
        isDirect: Boolean = false,
        heroes: List<UserId> = emptyList(),
        rawName: String? = null,
        inviter: UserId? = null,
        inviterName: String? = null,
        isSpace: Boolean = false,
    ): InboxRow = anInboxRow(id = id, name = rawName, kind = kind).copy(
        isDirect = isDirect,
        rawName = rawName,
        heroUserIds = heroes.toImmutableList(),
        isSpace = isSpace,
        inviteSender = inviter?.let {
            InviteSender(
                userId = it,
                displayName = inviterName ?: it.value,
                avatarData = AvatarData(id = it.value, name = inviterName, size = AvatarSize.InviteSender),
                membershipChangeReason = null,
            )
        },
    )

    private fun hidden(row: InboxRow, hiddenRoomIds: Set<RoomId> = emptySet()) = InboxHideRules.isHidden(row, hiddenRoomIds, bots)

    @Test
    fun `a management room the registry reports is hidden`() {
        val room = row(1, rawName = "WhatsApp bridge")
        assertThat(hidden(room, hiddenRoomIds = setOf(room.roomId))).isTrue()
        assertThat(hidden(room)).isFalse()
    }

    @Test
    fun `a direct room with only the bot is hidden, one with a person is not`() {
        assertThat(hidden(row(1, isDirect = true, heroes = listOf(bot)))).isTrue()
        assertThat(hidden(row(2, isDirect = true, heroes = listOf(friend)))).isFalse()
        assertThat(hidden(row(3, isDirect = true, heroes = listOf(bot, friend)))).isFalse()
        // Not direct: a group the bot is in is a bridged chat.
        assertThat(hidden(row(4, isDirect = false, heroes = listOf(bot)))).isFalse()
    }

    @Test
    fun `an invite from the bot to a room with no name and only the bot is hidden`() {
        assertThat(hidden(row(1, kind = InboxRowKind.INVITE, isDirect = true, heroes = listOf(bot), inviter = bot))).isTrue()
        // Named after the bot itself.
        val namedAfterBot = row(3, kind = InboxRowKind.INVITE, heroes = listOf(bot), rawName = "WA bot", inviter = bot, inviterName = "WA bot")
        assertThat(hidden(namedAfterBot)).isTrue()
    }

    @Test
    fun `an unnamed invite from the bot whose members are not known as only the bot stays`() {
        // Element's heroes are empty for every room that is not a direct chat with one other member: an unnamed group
        // the bot invites the user back to (M4 keeps those), or a bridged direct chat with the bot and a contact.
        assertThat(hidden(row(1, kind = InboxRowKind.INVITE, inviter = bot))).isFalse()
        assertThat(hidden(row(2, kind = InboxRowKind.INVITE, isDirect = true, inviter = bot))).isFalse()
        // A group whose heroes are the bot and a person.
        assertThat(hidden(row(3, kind = InboxRowKind.INVITE, heroes = listOf(bot, friend), inviter = bot))).isFalse()
    }

    @Test
    fun `other invites from the bot stay`() {
        // A named chat (M4 keeps declined and left bridged chats as invites).
        assertThat(hidden(row(1, kind = InboxRowKind.INVITE, rawName = "Family", inviter = bot))).isFalse()
        // A direct chat with a contact.
        assertThat(hidden(row(2, kind = InboxRowKind.INVITE, isDirect = true, heroes = listOf(friend), inviter = bot))).isFalse()
        // A community space.
        assertThat(hidden(row(3, kind = InboxRowKind.INVITE, isSpace = true, inviter = bot))).isFalse()
        // An invite from a person.
        assertThat(hidden(row(4, kind = InboxRowKind.INVITE, isDirect = true, heroes = listOf(friend), inviter = friend))).isFalse()
    }

    @Test
    fun `with no bots known only reported rooms are hidden`() {
        val room = row(1, isDirect = true, heroes = listOf(bot))
        assertThat(InboxHideRules.isHidden(room, emptySet(), emptySet())).isFalse()
    }

    @Test
    fun `apply drops hidden rows and badges chats, not invites`() {
        val badge = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)
        val chat = row(1, rawName = "Family")
        val botRoom = row(2, isDirect = true, heroes = listOf(bot))
        val invite = row(3, kind = InboxRowKind.INVITE, rawName = "Climbing", inviter = friend)
        val plain = row(4, rawName = "Matrix room")
        val rows = InboxHideRules.apply(
            rows = listOf(chat, botRoom, invite, plain),
            badges = mapOf(chat.roomId to badge, botRoom.roomId to badge, invite.roomId to badge),
            hiddenRoomIds = emptySet(),
            botUserIds = bots,
        )
        assertThat(rows.map { it.roomId }).containsExactly(chat.roomId, invite.roomId, plain.roomId).inOrder()
        assertThat(rows.map { it.network?.networkId }).containsExactly("whatsapp", null, null).inOrder()
        assertThat(rows[2]).isSameInstanceAs(plain)
    }
}
