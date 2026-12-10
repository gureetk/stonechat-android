/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.rig

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.OriginSource
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import ca.gureet.stonechat.features.networks.impl.client.ProvisioningClient
import ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.http.deriveWaitHttpClient
import ca.gureet.stonechat.features.networks.impl.login.LoginProgress
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.login.WebRefusalReason
import ca.gureet.stonechat.features.networks.impl.login.web.CookieLoginCollector
import ca.gureet.stonechat.features.networks.impl.login.web.UrlPolicy
import ca.gureet.stonechat.features.networks.impl.login.web.WebFeatures
import ca.gureet.stonechat.features.networks.impl.login.web.checkCookieStep
import ca.gureet.stonechat.features.networks.impl.login.LoginRunner
import ca.gureet.stonechat.features.networks.impl.login.toLoginFailure
import ca.gureet.stonechat.features.networks.impl.origin.BridgeInfoChoice
import ca.gureet.stonechat.features.networks.impl.origin.HomeserverStateClient
import ca.gureet.stonechat.features.networks.impl.origin.StateAnswer
import ca.gureet.stonechat.features.networks.impl.origin.chooseBridgeInfo
import ca.gureet.stonechat.features.networks.impl.origin.combineOrigins
import ca.gureet.stonechat.features.networks.impl.origin.labelOf
import ca.gureet.stonechat.features.networks.impl.origin.parseBridgeInfoEvent
import ca.gureet.stonechat.features.networks.impl.registry.DefaultBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.registry.HttpBridgeDirectory
import ca.gureet.stonechat.features.networks.impl.registry.RegistryConfig
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.impl.registry.toNetwork
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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

    /** M7: the rooms stonechat/testrig/scripts/make_fixtures.py made (--mode rig), or null when it did not run. */
    private val fixtures: RigFixtures? get() = RigFixtures.fromEnv(env)

    private val httpClient = deriveBridgeHttpClient(OkHttpClient(), keepInterceptor = { false })

    @Before
    fun setUp() {
        val names = listOf("RIG_HOMESERVER", "RIG_USER_ID", "RIG_USER_TOKEN", "RIG_FRESH_USER_ID", "RIG_FRESH_USER_TOKEN", "RIG_OUTSIDER_ROOM_ID")
        assumeTrue("rig environment not set", names.all { !env[it].isNullOrBlank() })
        // In the rig job the fixtures are made first: a missing or renamed key must fail, not skip the M7 checks.
        if (env["RIG_REQUIRE_FIXTURES"] == "1") {
            assertWithMessage("RIG_REQUIRE_FIXTURES is set, but a RIG_FIX_ variable is missing").that(fixtures).isNotNull()
        }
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
    fun `M12 a wrong password fails with the bridge's error, back is refused, and the runner completes a form login`() = io {
        val bridge = bridgeUrl()
        val client = client(freshUser, freshToken)
        fun describe(result: BridgeResult<LoginStep>): String = when (result) {
            is BridgeResult.Success -> "step ${result.value.javaClass.simpleName}"
            is BridgeResult.Failure -> when (val e = result.error) {
                is BridgeError.ServerError -> "ServerError HTTP ${e.httpStatus} ${e.errcode} \"${e.message}\" kind ${e.kind}"
                is BridgeError.BadStep -> "BadStep ${e.errcode} \"${e.message}\" kind ${e.kind}"
                is BridgeError.NotFound -> "NotFound \"${e.message}\" kind ${e.kind}"
                else -> e.javaClass.simpleName
            }
        }

        // A wrong password: the rig's bridge fails it (dummybridge answers an error for the password "incorrectpassword").
        val step = (client.startLogin(bridge, "password") as BridgeResult.Success).value as LoginStep.UserInput
        report("M12 password step: fields ${step.fields.map { "${it.id}:${it.rawType}" }}, canCancel ${step.canCancel}, txn_id ${step.txnId != null}")
        val back = client.cancelStep(bridge, step)
        report("M12 cancelStep (Back) on the password step: ${describe(back)}")
        val values = step.fields.associate { it.id to if (it.type == InputFieldType.PASSWORD) "incorrectpassword" else "rig-m12-wrong" }
        val wrong = client.submitUserInput(bridge, step, values)
        report("M12 wrong password: ${describe(wrong)} -> ${(wrong as? BridgeResult.Failure)?.error?.toLoginFailure()}")
        assertThat(wrong).isInstanceOf(BridgeResult.Failure::class.java)
        val again = client.submitUserInput(bridge, step, values)
        report("M12 the same submit again (same txn_id): ${describe(again)}")
        val cancelled = client.cancelLogin(bridge, step.loginId)
        report("M12 cancel after the failure: ${if (cancelled is BridgeResult.Success) "ok" else (cancelled as BridgeResult.Failure).error.javaClass.simpleName}")

        // The runner, as the screen drives it: the form, the answer, the end.
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val runner = LoginRunner(client, bridge, scope, scope)
            runner.start("password", null)
            val form = withTimeout(60_000) { runner.state.first { it is LoginProgress.NeedsInput || it is LoginProgress.Failed } }
            assertThat(form).isInstanceOf(LoginProgress.NeedsInput::class.java)
            val fields = (form as LoginProgress.NeedsInput).step.fields
            // The runner's state is written before the form is published, so another thread may answer it here.
            val taken = runner.submit(fields.associate { it.id to if (it.type == InputFieldType.PASSWORD) "rig-not-a-real-password" else "rig-m12-runner" })
            assertThat(taken).isTrue()
            val end = withTimeout(60_000) { runner.state.first { it == LoginProgress.Completed || it is LoginProgress.Failed } }
            report("M12 runner: form with ${fields.size} fields -> $end")
            assertThat(end).isEqualTo(LoginProgress.Completed)
        } finally {
            scope.cancel()
            val logins = (client.whoami(bridge) as? BridgeResult.Success)?.value?.logins.orEmpty()
            logins.filter { it.id == "rig-m12-runner" }.forEach { client.logout(bridge, it.id) }
        }
    }

    @Test
    fun `M15 the cookie and local storage flows decode with the rig's patched pages and the runner completes a web login`() = io {
        val bridge = bridgeUrl()
        val client = client(freshUser, freshToken)
        val flows = (client.loginFlows(bridge) as BridgeResult.Success).value.map { it.id }
        report("M15 flows: $flows")
        assumeTrue("the bridge has no cookie flows (published image?)", "cookies" in flows && "localstorage" in flows)

        val cookies = (client.startLogin(bridge, "cookies") as BridgeResult.Success).value
        assertThat(cookies).isInstanceOf(LoginStep.Cookies::class.java)
        cookies as LoginStep.Cookies
        val cookieSources = cookies.fields.flatMap { field -> field.sources.map { "${field.id}:${it.rawType}:${it.name}@${it.cookieDomain}" } }
        val required = cookies.fields.map { "${it.id}=${it.required}" }
        report("M15 cookies step: url host ${UrlPolicy.displayHost(cookies.url)}, required $required, sources $cookieSources")
        assertThat(cookies.url).startsWith("http://localhost:29330/pages/")
        assertThat(cookies.fields.map { it.id }).containsExactly("username", "password")
        assertThat(cookies.fields.flatMap { it.sources }.map { it.type to it.cookieDomain }.distinct())
            .containsExactly(CookieSourceType.COOKIE to "localhost")
        assertThat(checkCookieStep(cookies, WebFeatures.ALL, isDebug = true)).isNull()
        assertThat(checkCookieStep(cookies, WebFeatures.ALL, isDebug = false)).isEqualTo(WebRefusalReason.URL_BLOCKED)
        // A wrong password: dummybridge fails it, as for the form.
        val wrong = client.submitCookies(bridge, cookies, mapOf("username" to "rig-m15-wrong", "password" to "incorrectpassword"))
        report("M15 wrong password through submitCookies: ${(wrong as? BridgeResult.Failure)?.error?.javaClass?.simpleName ?: "success?"}")
        assertThat(wrong).isInstanceOf(BridgeResult.Failure::class.java)
        client.cancelLogin(bridge, cookies.loginId)

        val storage = (client.startLogin(bridge, "localstorage") as BridgeResult.Success).value as LoginStep.Cookies
        val storageSources = storage.fields.flatMap { f -> f.sources.map { "${f.id}:${it.rawType}:${it.name}" } }
        report("M15 local storage step: url host ${UrlPolicy.displayHost(storage.url)}, sources $storageSources")
        assertThat(storage.url).startsWith("http://localhost:29330/pages/")
        assertThat(storage.fields.flatMap { it.sources }.map { it.type }.distinct()).containsExactly(CookieSourceType.LOCAL_STORAGE)
        // Without the message listener, local storage cannot be read: the step is refused before the page loads.
        assertThat(checkCookieStep(storage, WebFeatures.NONE, isDebug = true)).isEqualTo(WebRefusalReason.SOURCES_NOT_COLLECTABLE)
        client.cancelLogin(bridge, storage.loginId)

        // The runner, as the web screen drives it: the page's values (here typed in), Done, the end.
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val runner = LoginRunner(client, bridge, scope, scope, webCheck = { checkCookieStep(it, WebFeatures.ALL, isDebug = true) })
            runner.start("cookies", null)
            val web = withTimeout(60_000) {
                runner.state.first { it is LoginProgress.NeedsWeb || it is LoginProgress.Failed || it is LoginProgress.WebRefused }
            }
            assertThat(web).isInstanceOf(LoginProgress.NeedsWeb::class.java)
            val collector = CookieLoginCollector((web as LoginProgress.NeedsWeb).step)
            collector.onCookies("http://localhost:29330/pages/cookies.html", "username=rig-m15-runner; password=rig-not-a-real-password")
            assertThat(collector.state.readyForAutoSubmit).isTrue()
            assertThat(runner.submitWeb(collector.state.values.asMap())).isTrue()
            val end = withTimeout(60_000) { runner.state.first { it == LoginProgress.Completed || it is LoginProgress.Failed } }
            report("M15 runner: web step -> $end")
            assertThat(end).isEqualTo(LoginProgress.Completed)
        } finally {
            scope.cancel()
            val logins = (client.whoami(bridge) as? BridgeResult.Success)?.value?.logins.orEmpty()
            logins.filter { it.id == "rig-m15-runner" }.forEach { client.logout(bridge, it.id) }
        }

        // The rig's pages answer where the patched bridge points.
        val page = OkHttpClient().newCall(Request.Builder().url("http://localhost:29330/pages/cookies.html").build()).execute().use { it.body.string() }
        assertThat(page).contains("Rig page")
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
                // M7: with the fixtures, also wait until the nested spaces and their chats are joined.
                val nestedJoined = fixtures?.treeRooms.orEmpty().all { gateway.membership(it) == RoomMembership.JOINED }
                if (!result.needsAnotherRefresh && gateway.membership(space) == RoomMembership.JOINED &&
                    registry.roomsOf(whoami.networkId!!).isNotEmpty() && nestedJoined) {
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
            fixtures?.let { checkNested(it, registry, gateway, whoami.networkId) }
        } finally {
            scope.cancel()
        }
    }

    /**
     * M7 Part 1 on the rig: the community, the invited community and the guild > category > chat chain the bot made are
     * joined; their chats get the badge from bridge info, not from the walk (second M7 audit, B1); the outsider's space
     * that claims the bridge space as its parent is not followed.
     */
    private suspend fun checkNested(fx: RigFixtures, registry: DefaultBridgeRegistry, gateway: HttpRoomGateway, networkId: String) {
        gateway.poll()
        // The SDK's level 1: a child space of a joined top space lists all its descendants.
        val guildFilter = gateway.spaceFilters.value.firstOrNull { it.spaceId == fx.guild }
        report("level 1 filter of the guild: ${guildFilter?.descendants?.size ?: "absent"} rooms, " +
            "holds the category ${guildFilter?.descendants?.contains(fx.category)}, holds the guild chat ${guildFilter?.descendants?.contains(fx.guildChat)}")
        assertThat(guildFilter).isNotNull()
        assertThat(guildFilter!!.descendants).containsAtLeast(fx.category, fx.guildChat)

        val rooms = registry.roomsOf(networkId)
        val nestedChats = fx.communityChats + fx.invitedChat + fx.guildChat
        // What the inbox does for a row: read the room's bridge info from the homeserver and combine it with the registry.
        val ownServer = bridgedUser.value.substringAfter(':')
        val reader = HomeserverStateClient(homeserver, { bridgedToken }, httpClient, allowCleartext = true)
        val found = nestedChats.associateWith { room ->
            (reader.bridgeInfoEvents(room) as? StateAnswer.Events)
                ?.let { chooseBridgeInfo(it.events.mapNotNull(::parseBridgeInfoEvent), ownServer).candidates }
                .orEmpty()
        }
        val origins = combineOrigins(registry.roomBadges.value, registry.networks.value, found, emptyMap(), ownServer)
        report("nested: ${nestedChats.count { it in rooms }} of ${nestedChats.size} chats badged by the walk, " +
            "${nestedChats.count { origins.badges[it]?.networkId == networkId }} by bridge info, " +
            "joined ${(fx.treeRooms).count { gateway.membership(it) == RoomMembership.JOINED }} of ${fx.treeRooms.size} tree rooms; " +
            "outsider space ${gateway.membership(fx.outsiderSpace)}, its chat badged ${registry.networkFor(fx.outsiderChat) != null}")
        fx.treeRooms.forEach { assertThat(gateway.membership(it)).isEqualTo(RoomMembership.JOINED) }
        nestedChats.forEach {
            assertThat(registry.networkFor(it)).isNull()
            assertThat(rooms).doesNotContain(it)
            assertThat(origins.badges[it]?.networkId).isEqualTo(networkId)
            assertThat(origins.sources[it]).isEqualTo(OriginSource.BRIDGE_INFO)
        }
        // The spaces themselves are not chats of the network.
        assertThat(rooms).containsNoneOf(fx.community, fx.invitedCommunity, fx.guild, fx.category)
        // The outsider's space claims the bridge space as its parent; it is not followed and its chat gets no badge.
        assertThat(registry.networkFor(fx.outsiderSpace)).isNull()
        assertThat(registry.networkFor(fx.outsiderChat)).isNull()
        assertThat(rooms).containsNoneOf(fx.outsiderSpace, fx.outsiderChat, fx.spoof, fx.selfNamed, fx.legacy, fx.plain)
    }

    @Test
    fun `M7 the state client reads bridge info from the homeserver, and the trust rule rejects the spoof`() = io {
        val fx = fixtures
        assumeTrue("rig fixtures not made", fx != null)
        fx!!
        val ownServer = bridgedUser.value.substringAfter(':')
        val reader = HomeserverStateClient(homeserver, { bridgedToken }, httpClient, allowCleartext = true)
        fun choose(answer: StateAnswer): BridgeInfoChoice? = (answer as? StateAnswer.Events)?.let { events ->
            chooseBridgeInfo(events.events.mapNotNull(::parseBridgeInfoEvent), ownServer)
        }
        // The protocol ID is the bridge type, which can differ from whoami's network_id; it still names the network.
        val bridge = bridgeUrl()
        val network = (client(bridgedUser, bridgedToken).whoami(bridge) as BridgeResult.Success).value.toNetwork(bridge)
        val networks = listOf(network)

        val legacy = reader.bridgeInfoEvents(fx.legacy)
        val legacyChoice = choose(legacy)
        val legacyLabel = legacyChoice?.let { labelOf(it.candidates, ownServer, networks) }
        report("legacy chat: ${legacy.javaClass.simpleName}, ${(legacy as? StateAnswer.Events)?.events?.size} bridge info events, " +
            "candidates ${legacyChoice?.candidates?.size}, protocol ${legacyLabel?.first?.protocolId}, labelled ${legacyLabel?.second?.networkId}")
        assertThat(legacyLabel?.first?.protocolId).isEqualTo(fx.protocolId)
        assertThat(legacyLabel?.first?.bridgeBot).isEqualTo(fx.bot)
        assertThat(legacyLabel?.first?.groupId).isNull()

        val origins = combineOrigins(emptyMap(), networks, mapOf(fx.legacy to legacyChoice!!.candidates), emptyMap(), ownServer)
        report("protocol ${fx.protocolId}, network_id ${network.networkId}, bridge type ${network.bridgeType}: " +
            "the legacy chat's badge is ${origins.badges[fx.legacy]?.networkId}")
        assertThat(origins.badges[fx.legacy]?.networkId).isEqualTo(fx.networkId)

        val community = reader.bridgeInfoEvents(fx.communityChats.first())
        val communityLabel = choose(community)?.let { labelOf(it.candidates, ownServer, networks) }
        report("community chat: ${community.javaClass.simpleName}, network ${communityLabel?.first?.groupName}")
        assertThat(communityLabel?.first?.protocolId).isEqualTo(fx.protocolId)
        assertThat(communityLabel?.first?.groupName).isEqualTo("Fixture community")

        val spoof = reader.bridgeInfoEvents(fx.spoof)
        val spoofChoice = choose(spoof)
        report("spoof chat: ${spoof.javaClass.simpleName}, candidates ${spoofChoice?.candidates?.size}, untrusted ${spoofChoice?.untrusted}")
        assertThat(spoofChoice?.candidates).isEmpty()
        assertThat(spoofChoice?.untrusted).isEqualTo(1)

        // M7 audit, finding 12: an ordinary user of the same server names themself as bridgebot. The first half of the
        // trust rule passes (sender is the named bot, on the user's server); the registry match must refuse it.
        val selfNamed = reader.bridgeInfoEvents(fx.selfNamed)
        val selfChoice = choose(selfNamed)
        val selfOrigins = combineOrigins(emptyMap(), networks, mapOf(fx.selfNamed to selfChoice!!.candidates), emptyMap(), ownServer)
        report("self-named chat: ${selfNamed.javaClass.simpleName}, candidates ${selfChoice.candidates.size} " +
            "(protocols ${selfChoice.candidates.map { it.protocolId }}), labelled ${labelOf(selfChoice.candidates, ownServer, networks) != null}, " +
            "badge ${selfOrigins.badges[fx.selfNamed]?.networkId}, chips ${selfOrigins.networks.map { it.networkId }}")
        assertThat(selfChoice.candidates.map { it.protocolId }).containsAtLeast(fx.protocolId, "fixture-fake")
        assertThat(labelOf(selfChoice.candidates, ownServer, networks)).isNull()
        assertThat(selfOrigins.badges).doesNotContainKey(fx.selfNamed)
        assertThat(selfOrigins.networks.map { it.networkId }).doesNotContain("fixture-fake")

        val plain = reader.bridgeInfoEvents(fx.plain)
        report("plain chat: ${plain.javaClass.simpleName}, ${(plain as? StateAnswer.Events)?.events?.size} bridge info events")
        assertThat(plain).isEqualTo(StateAnswer.Events(emptyList()))

        // A room the user is not in: the outsider's own room, never joined.
        val notMember = reader.bridgeInfoEvents(outsiderRoom)
        report("a room the user only has an invite to: ${notMember.javaClass.simpleName}")
        assertThat(notMember).isEqualTo(StateAnswer.NotReadable)
    }
}

/** M7: room IDs written by make_fixtures.py --mode rig. */
private data class RigFixtures(
    val networkId: String,
    /** `protocol.id` of the bridge's own chats, copied into the fixtures. */
    val protocolId: String,
    val bot: UserId,
    val community: RoomId,
    val communityChats: List<RoomId>,
    val invitedCommunity: RoomId,
    val invitedChat: RoomId,
    val guild: RoomId,
    val category: RoomId,
    val guildChat: RoomId,
    val spoof: RoomId,
    /** M7 audit: an ordinary user's room whose bridge info names that user as bridgebot. */
    val selfNamed: RoomId,
    val outsiderSpace: RoomId,
    val outsiderChat: RoomId,
    val legacy: RoomId,
    val plain: RoomId,
) {
    /** The rooms the registry must join: every room of the bot's tree. */
    val treeRooms: List<RoomId> get() = listOf(community, invitedCommunity, invitedChat, guild, category, guildChat) + communityChats

    companion object {
        fun fromEnv(env: Map<String, String>): RigFixtures? {
            fun id(name: String) = env[name]?.takeIf { it.isNotBlank() }?.let(::RoomId)
            return RigFixtures(
                networkId = env["RIG_NETWORK_ID"]?.takeIf { it.isNotBlank() } ?: return null,
                protocolId = env["RIG_FIX_PROTOCOL_ID"]?.takeIf { it.isNotBlank() } ?: return null,
                bot = env["RIG_BOT_USER_ID"]?.takeIf { it.isNotBlank() }?.let(::UserId) ?: return null,
                community = id("RIG_FIX_COMMUNITY") ?: return null,
                communityChats = env["RIG_FIX_COMMUNITY_CHATS"]?.split(',')?.filter { it.isNotBlank() }?.map(::RoomId) ?: return null,
                invitedCommunity = id("RIG_FIX_INVITED_COMMUNITY") ?: return null,
                invitedChat = id("RIG_FIX_INVITED_CHAT") ?: return null,
                guild = id("RIG_FIX_GUILD") ?: return null,
                category = id("RIG_FIX_CATEGORY") ?: return null,
                guildChat = id("RIG_FIX_GUILD_CHAT") ?: return null,
                spoof = id("RIG_FIX_SPOOF") ?: return null,
                selfNamed = id("RIG_FIX_SELF_NAMED") ?: return null,
                outsiderSpace = id("RIG_FIX_OUTSIDER_SPACE") ?: return null,
                outsiderChat = id("RIG_FIX_OUTSIDER_CHAT") ?: return null,
                legacy = id("RIG_FIX_LEGACY") ?: return null,
                plain = id("RIG_FIX_PLAIN") ?: return null,
            )
        }
    }
}
