/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.rig

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import ca.gureet.stonechat.features.networks.impl.client.ProvisioningClient
import ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.http.deriveWaitHttpClient
import ca.gureet.stonechat.features.networks.impl.registry.DefaultBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.registry.HttpBridgeDirectory
import ca.gureet.stonechat.features.networks.impl.registry.RegistryConfig
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Runs the networks code against the CI test rig (Tuwunel and the bridgev2 test bridge, see stonechat/testrig).
 * Needs the environment written by stonechat/testrig/scripts/rig_user.py. Without it, it skips itself;
 * the workflow stonechat-networks-rig.yml fails when it was skipped.
 * The SDK is replaced by [HttpRoomGateway], so this does not check the real SDK.
 */
class BridgeRigTest {
    private val env = System.getenv()
    private val homeserver get() = env.getValue("RIG_HOMESERVER").trimEnd('/')
    private val bridgedUser get() = UserId(env.getValue("RIG_USER_ID"))
    private val bridgedToken get() = env.getValue("RIG_USER_TOKEN")
    private val freshUser get() = UserId(env.getValue("RIG_FRESH_USER_ID"))
    private val freshToken get() = env.getValue("RIG_FRESH_USER_TOKEN")
    private val outsiderRoom get() = RoomId(env.getValue("RIG_OUTSIDER_ROOM_ID"))

    private val httpClient = deriveBridgeHttpClient(OkHttpClient(), keepInterceptor = { false })

    @Before
    fun setUp() {
        val names = listOf("RIG_HOMESERVER", "RIG_USER_ID", "RIG_USER_TOKEN", "RIG_FRESH_USER_ID", "RIG_FRESH_USER_TOKEN", "RIG_OUTSIDER_ROOM_ID")
        assumeTrue("rig environment not set", names.all { !env[it].isNullOrBlank() })
    }

    // Shared like in production: the client only calls bridges this test's discovery has listed.
    private val discovered = DiscoveredBridges()

    private fun client(user: UserId, token: String) = ProvisioningClient(
        userId = user,
        tokens = { token },
        httpClient = httpClient,
        waitHttpClient = deriveWaitHttpClient(httpClient, waitSeconds = 60),
        allowCleartext = true,
        isDiscovered = discovered::contains,
    )

    private fun io(block: suspend () -> Unit) = runBlocking { withContext(Dispatchers.IO) { block() } }

    private suspend fun bridgeUrl(): String {
        val found = BridgeDiscovery(httpClient, allowCleartext = true, discovered = discovered).discover(serverName = null, homeserverUrl = homeserver)
        assertThat(found).isInstanceOf(DiscoveryResult.Found::class.java)
        return (found as DiscoveryResult.Found).bridgeUrls.single()
    }

    private fun report(line: String) = println("RIG: $line")

    @Test
    fun `discovery finds the rig bridge through the well-known file`() = io {
        val found = BridgeDiscovery(httpClient, allowCleartext = true).discover(serverName = null, homeserverUrl = homeserver)
        assertThat(found).isEqualTo(DiscoveryResult.Found(listOf("http://localhost:29320")))
        // Without the debug flag the cleartext rig homeserver is not even asked, and known bridges would be kept.
        assertThat(BridgeDiscovery(httpClient, allowCleartext = false).discover(null, homeserver)).isEqualTo(DiscoveryResult.CouldNotAsk)
        report("discovery: http://localhost:29320 from $homeserver/.well-known/matrix/mautrix")
    }

    @Test
    fun `a call without user_id is refused`() = io {
        val bridge = bridgeUrl()
        val request = Request.Builder().url("$bridge/_matrix/provision/v3/logins").header("Authorization", "Bearer $freshToken").build()
        val code = httpClient.newCall(request).execute().use { it.code }
        assertThat(code).isAnyOf(401, 403)
        report("call without user_id: HTTP $code")
    }

    @Test
    fun `a fresh user sees the bridge, logs in through the typed steps, and logs out`() = io {
        val bridge = bridgeUrl()
        val client = client(freshUser, freshToken)

        val before = (client.whoami(bridge) as BridgeResult.Success).value
        report("whoami before login: network ${before.networkId} (${before.networkName}), bot ${before.botUserId}, " +
            "flows ${before.loginFlows.map { it.id }}, logins ${before.logins.size}, version ${client.knownVersion(bridge)}")
        assertThat(before.networkId).isNotEmpty()
        assertThat(before.botUserId).isNotEmpty()
        assertThat(before.loginFlows.map { it.id }).contains("password")
        assertThat(before.logins).isEmpty()

        val flows = (client.loginFlows(bridge) as BridgeResult.Success).value
        assertThat(flows.map { it.id }).contains("password")

        var step = (client.startLogin(bridge, "password") as BridgeResult.Success).value
        val seen = mutableListOf(step.javaClass.simpleName)
        repeat(5) {
            val input = step as? LoginStep.UserInput ?: return@repeat
            val values = input.fields.associate { field ->
                field.id to if (field.type == InputFieldType.PASSWORD) "rig-not-a-real-password" else "rig-fresh-login"
            }
            step = (client.submitUserInput(bridge, input, values) as BridgeResult.Success).value
            seen += step.javaClass.simpleName
        }
        report("login steps: ${seen.joinToString(" -> ")}")
        assertThat(step).isInstanceOf(LoginStep.Complete::class.java)
        val loginId = (step as LoginStep.Complete).userLoginId
        assertThat(loginId).isNotEmpty()

        val after = (client.whoami(bridge) as BridgeResult.Success).value
        assertThat(after.logins.map { it.id }).contains(loginId)
        val ids = (client.logins(bridge) as BridgeResult.Success).value
        assertThat(ids).contains(loginId)

        assertThat(client.logout(bridge, loginId!!)).isEqualTo(BridgeResult.Success(Unit))
        val loggedOut = (client.whoami(bridge) as BridgeResult.Success).value
        assertThat(loggedOut.logins.map { it.id }).doesNotContain(loginId)
        report("logout: login removed; versions used: whoami/flows/start/step ${client.knownVersion(bridge)}, logins/logout v3")
    }

    @Test
    fun `the registry joins the bridge space and its chats, and leaves the outsider's invite alone`() = io {
        val bridge = bridgeUrl()
        val client = client(bridgedUser, bridgedToken)
        val whoami = (client.whoami(bridge) as BridgeResult.Success).value
        val space = whoami.logins.firstNotNullOfOrNull { it.spaceRoomId }
        report("whoami after the bridge connected: space_room ${if (space != null) "present" else "absent"}, logins ${whoami.logins.size}")
        assertThat(space).isNotNull()

        val gateway = HttpRoomGateway(homeserver, bridgedToken)
        gateway.poll()
        assertThat(gateway.membership(space!!)).isEqualTo(RoomMembership.INVITED)
        assertThat(gateway.membership(outsiderRoom)).isEqualTo(RoomMembership.INVITED)
        val bot = UserId(whoami.botUserId!!)
        report("invites before the registry: space from bot ${gateway.inviter(space) == bot}, outsider's from bot ${gateway.inviter(outsiderRoom) == bot}")
        assertThat(gateway.inviter(outsiderRoom)).isNotEqualTo(bot)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val registry = DefaultBridgeRegistry(
                directory = HttpBridgeDirectory(null, homeserver, BridgeDiscovery(httpClient, allowCleartext = true, discovered = discovered), client),
                gateway = gateway,
                store = null,
                scope = scope,
                config = RegistryConfig(pauseBetweenBatchesMs = 200, saveDelayMs = 0),
            )
            var rounds = 0
            val chatInviters = mutableMapOf<RoomId, UserId>()
            while (rounds < 15) {
                rounds++
                gateway.poll()
                chatInviters += gateway.lastInviters.filterKeys { it != space && it != outsiderRoom }
                val result = registry.refresh()
                report("refresh $rounds: $result")
                assertThat(result.discovery).isEqualTo(DiscoveryOutcome.FOUND)
                if (!result.needsAnotherRefresh && gateway.membership(space) == RoomMembership.JOINED && registry.roomsOf(whoami.networkId!!).isNotEmpty()) {
                    break
                }
                delay(2_000)
            }
            gateway.poll()
            val chats = registry.roomsOf(whoami.networkId!!)
            report("after $rounds refreshes: space ${gateway.membership(space)}, ${chats.size} chats, " +
                "joined ${chats.count { gateway.membership(it) == RoomMembership.JOINED }}, outsider ${gateway.membership(outsiderRoom)}")
            assertThat(registry.networks.value.single().reachability).isEqualTo(BridgeReachability.REACHABLE)
            assertThat(gateway.membership(space)).isEqualTo(RoomMembership.JOINED)
            assertThat(chats.size).isAtLeast(3)
            // bridgev2 sends chat invites from its bot; the registry relies on that.
            report("chat invites seen: ${chatInviters.size}, from the bot: ${chatInviters.values.count { it == bot }}")
            assertThat(chatInviters.keys).containsAtLeastElementsIn(chats)
            assertThat(chatInviters.values.toSet()).containsExactly(bot)
            chats.forEach { assertThat(gateway.membership(it)).isEqualTo(RoomMembership.JOINED) }
            chats.forEach { assertThat(registry.networkFor(it)?.networkId).isEqualTo(whoami.networkId) }
            assertThat(gateway.membership(outsiderRoom)).isEqualTo(RoomMembership.INVITED)
            assertThat(gateway.joinCalls).doesNotContain(outsiderRoom)
            assertThat(registry.networkFor(outsiderRoom)).isNull()
            assertThat(registry.botUserIds.value.map { it.value }).contains(whoami.botUserId)
        } finally {
            scope.cancel()
        }
    }
}
