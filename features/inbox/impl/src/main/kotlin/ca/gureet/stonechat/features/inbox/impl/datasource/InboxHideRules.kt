/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxNetwork
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.isBridgeBotRoom
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * Which rows the inbox hides: the bridges' plumbing (M7 brief, decision 6). A hidden room stays reachable by a
 * notification or a link; it is only left out of the list. M8's favourites and search must apply the same rules.
 */
object InboxHideRules {
    fun isHidden(row: InboxRow, hiddenRoomIds: Set<RoomId>, botUserIds: Set<UserId>): Boolean {
        // (a) A management room a bridge reported.
        if (row.roomId in hiddenRoomIds) return true
        if (botUserIds.isEmpty()) return false
        return when (row.kind) {
            // (b) A direct room whose only other member is a bridge bot. Heroes can be empty before the members load:
            // then the row shows, and is checked again when its summary changes.
            InboxRowKind.CHAT, InboxRowKind.KNOCKED -> isBridgeBotRoom(row.isDirect, row.heroUserIds, botUserIds)
            // (c) An invite from a bridge bot to a chat with only the bot: the management room before it is accepted.
            InboxRowKind.INVITE -> isBotOnlyInvite(row, botUserIds)
        }
    }

    /**
     * An invite sent by a bridge bot, to a room with no name of its own (or the bot's name), whose one known member is
     * that bot. Element's heroes ([InboxRow.heroUserIds]) are empty for every room that is not a direct chat with one
     * other member, so "every hero is a bot" would be true of any unnamed group invite: the rule needs exactly one hero,
     * a bot. It leaves bot invites to named chats alone (M4 keeps declined and left bridged chats as invites on purpose),
     * and invites whose members are not known yet show until they are.
     */
    private fun isBotOnlyInvite(row: InboxRow, botUserIds: Set<UserId>): Boolean {
        val sender = row.inviteSender ?: return false
        if (sender.userId !in botUserIds) return false
        if (row.isSpace) return false
        if (row.heroUserIds.size != 1 || row.heroUserIds.single() !in botUserIds) return false
        val ownName = row.rawName
        return ownName.isNullOrBlank() || ownName == sender.displayName
    }

    /** Drops the hidden rows and sets each remaining chat's [InboxRow.network] from [badges]. Invites get no badge. */
    fun apply(
        rows: List<InboxRow>,
        badges: Map<RoomId, NetworkBadge>,
        hiddenRoomIds: Set<RoomId>,
        botUserIds: Set<UserId>,
    ): ImmutableList<InboxRow> = rows.mapNotNull { row ->
        if (isHidden(row, hiddenRoomIds, botUserIds)) return@mapNotNull null
        val network = if (row.kind == InboxRowKind.INVITE) null else badges[row.roomId]?.toInboxNetwork()
        if (network == row.network) row else row.copy(network = network)
    }.toImmutableList()
}

internal fun NetworkBadge.toInboxNetwork() = InboxNetwork(networkId = networkId, name = name, iconMxcUrl = iconMxcUrl)
