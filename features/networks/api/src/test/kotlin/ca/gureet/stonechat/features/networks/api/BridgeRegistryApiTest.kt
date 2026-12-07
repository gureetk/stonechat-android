/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import org.junit.Test

class BridgeRegistryApiTest {
    private val bot = UserId("@whatsappbot:example.org")
    private val friend = UserId("@friend:example.org")

    @Test
    fun `a direct room with only a bridge bot is a bot room`() {
        assertThat(isBridgeBotRoom(isDirect = true, otherMemberIds = listOf(bot), botUserIds = setOf(bot))).isTrue()
    }

    @Test
    fun `other rooms are not bot rooms`() {
        assertThat(isBridgeBotRoom(isDirect = false, otherMemberIds = listOf(bot), botUserIds = setOf(bot))).isFalse()
        assertThat(isBridgeBotRoom(isDirect = true, otherMemberIds = listOf(friend), botUserIds = setOf(bot))).isFalse()
        assertThat(isBridgeBotRoom(isDirect = true, otherMemberIds = listOf(bot, friend), botUserIds = setOf(bot))).isFalse()
        assertThat(isBridgeBotRoom(isDirect = true, otherMemberIds = emptyList(), botUserIds = setOf(bot))).isFalse()
        assertThat(isBridgeBotRoom(isDirect = true, otherMemberIds = listOf(bot), botUserIds = emptySet())).isFalse()
    }

    @Test
    fun `login states are read from state_event`() {
        assertThat(LoginState.fromStateEvent("CONNECTED")).isEqualTo(LoginState.Connected)
        assertThat(LoginState.fromStateEvent("CONNECTING")).isEqualTo(LoginState.Connecting)
        assertThat(LoginState.fromStateEvent("TRANSIENT_DISCONNECT")).isEqualTo(LoginState.TransientDisconnect)
        assertThat(LoginState.fromStateEvent("BAD_CREDENTIALS")).isEqualTo(LoginState.BadCredentials)
        assertThat(LoginState.fromStateEvent("UNKNOWN_ERROR")).isEqualTo(LoginState.UnknownError)
        assertThat(LoginState.fromStateEvent("LOGGED_OUT")).isEqualTo(LoginState.Unknown("LOGGED_OUT"))
        assertThat(LoginState.fromStateEvent(null)).isEqualTo(LoginState.Unknown(""))
    }

    @Test
    fun `another refresh is needed while work remains`() {
        assertThat(RefreshResult(DiscoveryOutcome.FOUND).needsAnotherRefresh).isFalse()
        assertThat(RefreshResult(DiscoveryOutcome.FOUND, spacesJoined = 1).needsAnotherRefresh).isTrue()
        assertThat(RefreshResult(DiscoveryOutcome.FOUND, spacesPending = 1).needsAnotherRefresh).isTrue()
        assertThat(RefreshResult(DiscoveryOutcome.FOUND, invitesRemaining = 1).needsAnotherRefresh).isTrue()
    }
}
