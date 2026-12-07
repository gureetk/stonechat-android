/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.impl.registry.A_BRIDGE_URL
import ca.gureet.stonechat.features.networks.impl.registry.ANOTHER_BRIDGE_URL
import ca.gureet.stonechat.features.networks.impl.registry.aLogin
import ca.gureet.stonechat.features.networks.impl.registry.aWhoami
import ca.gureet.stonechat.features.networks.impl.registry.toNetwork
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NetworkSectionsTest {
    @Test
    fun `a bridge without logins is available, a connected login is connected`() {
        val sections = networkSections(
            listOf(
                aWhoami(logins = listOf(aLogin())).toNetwork(A_BRIDGE_URL),
                aWhoami(networkId = "signal", name = "Signal", logins = emptyList()).toNetwork(ANOTHER_BRIDGE_URL),
            ),
            manualBridgeUrls = emptySet(),
        )
        assertThat(sections.connected.map { it.networkName }).containsExactly("WhatsApp")
        assertThat(sections.connected.single().status).isEqualTo(RowStatus.CONNECTED)
        assertThat(sections.connected.single().loginId).isEqualTo("login-1")
        assertThat(sections.available.map { it.networkName }).containsExactly("Signal")
        assertThat(sections.available.single().status).isEqualTo(RowStatus.NOT_CONNECTED)
        assertThat(sections.available.single().canConnect).isTrue()
        assertThat(sections.needsAttention).isEmpty()
    }

    @Test
    fun `logins that are signed out or failing need attention, reconnecting ones stay connected`() {
        val network = aWhoami(
            logins = listOf(
                aLogin(id = "a", state = LoginState.BadCredentials),
                aLogin(id = "b", state = LoginState.UnknownError),
                aLogin(id = "c", state = LoginState.TransientDisconnect),
                aLogin(id = "d", state = LoginState.Connecting),
            )
        ).toNetwork(A_BRIDGE_URL)
        val sections = networkSections(listOf(network), emptySet())
        assertThat(sections.needsAttention.map { it.loginId to it.status })
            .containsExactly("a" to RowStatus.SIGNED_OUT, "b" to RowStatus.LOGIN_ERROR).inOrder()
        assertThat(sections.connected.map { it.loginId to it.status })
            .containsExactly("c" to RowStatus.RECONNECTING, "d" to RowStatus.CONNECTING).inOrder()
    }

    @Test
    fun `a bridge problem puts its rows under needs attention, with or without logins`() {
        val unreachable = aWhoami().toNetwork(A_BRIDGE_URL).copy(reachability = BridgeReachability.UNREACHABLE)
        val refused = aWhoami(networkId = "signal", logins = emptyList()).toNetwork(ANOTHER_BRIDGE_URL)
            .copy(reachability = BridgeReachability.UNAUTHORISED)
        val sections = networkSections(listOf(unreachable, refused), emptySet())
        assertThat(sections.needsAttention.map { it.status }).containsExactly(RowStatus.UNREACHABLE, RowStatus.UNAUTHORISED).inOrder()
        assertThat(sections.connected).isEmpty()
        assertThat(sections.available).isEmpty()
    }

    @Test
    fun `a bridge not checked yet shows what was known`() {
        val network = aWhoami().toNetwork(A_BRIDGE_URL).copy(reachability = BridgeReachability.NOT_CHECKED)
        assertThat(networkSections(listOf(network), emptySet()).connected).hasSize(1)
    }

    @Test
    fun `bridges added by hand are marked, and the account name falls back to the profile name`() {
        val network = aWhoami(logins = listOf(aLogin().copy(name = ""))).toNetwork(A_BRIDGE_URL)
        val row = networkSections(listOf(network), setOf(A_BRIDGE_URL)).connected.single()
        assertThat(row.isManual).isTrue()
        assertThat(row.accountName).isEqualTo("Test User")
    }

    @Test
    fun `a row's text form leaves out the account name, login ID, phone number and bridge address`() {
        val row = networkSections(listOf(aWhoami().toNetwork(A_BRIDGE_URL)), emptySet()).connected.single()
        val text = row.toString()
        assertThat(text).doesNotContain("Test login")
        assertThat(text).doesNotContain("login-1")
        assertThat(text).doesNotContain("+10000000000")
        assertThat(text).doesNotContain(A_BRIDGE_URL)
        assertThat(text).doesNotContain("bridges.example.org")
    }

    @Test
    fun `a row's list key does not contain the login ID or the address, and differs per login`() {
        val network = aWhoami(logins = listOf(aLogin(id = "+10000000000"), aLogin(id = "login-2"))).toNetwork(A_BRIDGE_URL)
        val rows = networkSections(listOf(network), emptySet()).connected
        assertThat(rows.map { it.key }.distinct()).hasSize(2)
        rows.forEach { row ->
            assertThat(row.key).doesNotContain("+10000000000")
            assertThat(row.key).doesNotContain("bridges.example.org")
        }
    }

    @Test
    fun `a login listed twice by the bridge gives one row`() {
        val network = aWhoami(logins = listOf(aLogin(id = "login-1"), aLogin(id = "login-1"))).toNetwork(A_BRIDGE_URL)
        assertThat(networkSections(listOf(network), emptySet()).connected).hasSize(1)
    }

    @Test
    fun `a login state this version does not know needs attention`() {
        val network = aWhoami(logins = listOf(aLogin(state = LoginState.Unknown("SOMETHING_NEW")))).toNetwork(A_BRIDGE_URL)
        val sections = networkSections(listOf(network), emptySet())
        assertThat(sections.connected).isEmpty()
        assertThat(sections.needsAttention.single().status).isEqualTo(RowStatus.LOGIN_ERROR)
    }
}
