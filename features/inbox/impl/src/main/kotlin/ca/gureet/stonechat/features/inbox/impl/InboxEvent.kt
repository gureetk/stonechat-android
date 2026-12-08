/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import io.element.android.features.invite.api.InviteData

sealed interface InboxEvent {
    data class UpdateVisibleRange(val range: IntRange) : InboxEvent
    data class AcceptInvite(val inviteData: InviteData) : InboxEvent
    data class DeclineInvite(val inviteData: InviteData) : InboxEvent
}
