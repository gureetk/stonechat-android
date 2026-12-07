/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.di

import ca.gureet.stonechat.features.networks.impl.NetworksFlowNode
import ca.gureet.stonechat.features.networks.impl.toInputs
import com.google.common.truth.Truth.assertThat
import org.junit.Test

private const val WHATSAPP = "https://bridges.example.org/whatsapp"
private const val A_LOGIN_ID = "+10000000000"

class ReconnectKeysTest {
    @Test
    fun `a key never holds the login ID, and finds it in the same run`() {
        val keys = ReconnectKeys()
        val key = keys.remember(A_LOGIN_ID)
        assertThat(key).doesNotContain(A_LOGIN_ID)
        assertThat(keys.loginId(key)).isEqualTo(A_LOGIN_ID)
        // Each sign-in-again gets its own key.
        assertThat(keys.remember(A_LOGIN_ID)).isNotEqualTo(key)
    }

    @Test
    fun `a key from before the app was stopped finds nothing`() {
        val key = ReconnectKeys().remember(A_LOGIN_ID)
        assertThat(ReconnectKeys().loginId(key)).isNull()
    }

    @Test
    fun `the login screen gets the login to sign in again while the key is known`() {
        val keys = ReconnectKeys()
        val target = NetworksFlowNode.NavTarget.Login(WHATSAPP, keys.remember(A_LOGIN_ID))
        val inputs = target.toInputs(keys::loginId)
        assertThat(inputs.bridgeUrl).isEqualTo(WHATSAPP)
        assertThat(inputs.existingLoginId).isEqualTo(A_LOGIN_ID)
        assertThat(inputs.reconnectLost).isFalse()
    }

    @Test
    fun `a sign in again restored after the app was stopped is marked lost, and starts no new account`() {
        val target = NetworksFlowNode.NavTarget.Login(WHATSAPP, "a-key-from-a-previous-run")
        val inputs = target.toInputs(ReconnectKeys()::loginId)
        assertThat(inputs.existingLoginId).isNull()
        assertThat(inputs.reconnectLost).isTrue()
    }

    @Test
    fun `a new login is not a sign in again`() {
        val inputs = NetworksFlowNode.NavTarget.Login(WHATSAPP, null).toInputs(ReconnectKeys()::loginId)
        assertThat(inputs.existingLoginId).isNull()
        assertThat(inputs.reconnectLost).isFalse()
    }

    @Test
    fun `the navigation target's text form leaves out the bridge address and the key`() {
        val key = ReconnectKeys().remember(A_LOGIN_ID)
        val text = NetworksFlowNode.NavTarget.Login(WHATSAPP, key).toString()
        assertThat(text).doesNotContain("bridges.example.org")
        assertThat(text).doesNotContain(key)
    }
}
