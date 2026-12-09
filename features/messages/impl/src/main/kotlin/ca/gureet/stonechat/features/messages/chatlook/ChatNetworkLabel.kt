/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.chatlook

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import io.element.android.features.messages.impl.R

/**
 * What the chat screen says about the chat's network: under the chat name ("WhatsApp · 4 people") and in the composer
 * hint ("Message on WhatsApp"). [peopleCount] is null when the chat is a direct chat or has nobody else in it.
 */
data class ChatNetworkLabel(
    val networkName: String,
    val peopleCount: Int?,
)

/** The label for a chat, or null for a chat outside every network (Element's look stays). */
fun chatNetworkLabel(
    badge: NetworkBadge?,
    isDm: Boolean,
    joinedMembersCount: Long,
): ChatNetworkLabel? {
    val name = badge?.name?.trim().orEmpty()
    if (name.isEmpty()) return null
    val people = if (!isDm && joinedMembersCount > 1) joinedMembersCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else null
    return ChatNetworkLabel(networkName = name, peopleCount = people)
}

/** The line under the chat name. */
@Composable
fun ChatNetworkLabel.subtitle(): String {
    val count = peopleCount ?: return networkName
    return pluralStringResource(R.plurals.screen_stonechat_chat_subtitle_people, count, networkName, count)
}

/** The hint of an empty composer. */
@Composable
fun ChatNetworkLabel.composerHint(): String = stringResource(R.string.screen_stonechat_chat_composer_hint, networkName)
