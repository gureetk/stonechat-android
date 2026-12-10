/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.http.deriveWaitHttpClient
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import okhttp3.Authenticator
import okhttp3.CookieJar
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Before
import org.junit.Test
import timber.log.Timber
import java.util.concurrent.TimeUnit

// Uses runBlocking rather than runTest: these tests wait on real sockets.
class ProvisioningClientTest {
    private lateinit var server: MockWebServer
    private lateinit var bridgeUrl: String
    private val userId = UserId("@user:example.org")
    private val tokens = ArrayDeque(listOf("token-1"))
    private var tokenReads = 0
    private lateinit var client: ProvisioningClient

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        bridgeUrl = server.url("/bridge").toString().trimEnd('/')
        val http = deriveBridgeHttpClient(OkHttpClient(), keepInterceptor = { false }, timeoutSeconds = 2)
        client = ProvisioningClient(
            userId = userId,
            tokens = {
                tokenReads++
                if (tokens.size > 1) tokens.removeFirst() else tokens.firstOrNull()
            },
            httpClient = http,
            waitHttpClient = deriveWaitHttpClient(http, waitSeconds = 1),
            // MockWebServer speaks http. The refusal of http in release builds is tested below.
            allowCleartext = true,
            // Discovery provenance is tested below.
            isDiscovered = { true },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun answer(code: Int, body: String = "{}") = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    private fun RecordedRequest.pathOnly() = requestUrl!!.encodedPath

    private fun io(block: suspend () -> Unit) = runBlocking { withContext(Dispatchers.IO) { block() } }

    @Test
    fun `whoami sends bearer, user_id and asks v4`() = io {
        answer(200, BridgeFixtures.WHOAMI_V4)
        val result = client.whoami(bridgeUrl)
        assertThat(result).isInstanceOf(BridgeResult.Success::class.java)
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.pathOnly()).isEqualTo("/bridge/_matrix/provision/v4/whoami")
        assertThat(request.requestUrl!!.queryParameter("user_id")).isEqualTo("@user:example.org")
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer token-1")
        assertThat(client.knownVersion(bridgeUrl)).isEqualTo(ApiVersion.V4)
    }

    @Test
    fun `whoami v4 decodes every part`() = io {
        answer(200, BridgeFixtures.WHOAMI_V4)
        val whoami = (client.whoami(bridgeUrl) as BridgeResult.Success).value
        assertThat(whoami.networkId).isEqualTo("whatsapp")
        assertThat(whoami.networkName).isEqualTo("WhatsApp")
        assertThat(whoami.networkIconMxcUrl).isEqualTo("mxc://example.org/whatsapp")
        assertThat(whoami.botUserId).isEqualTo("@whatsappbot:example.org")
        assertThat(whoami.managementRoomId).isEqualTo("!management:example.org")
        assertThat(whoami.commandPrefix).isEqualTo("!wa")
        val qr = whoami.loginFlows[0]
        assertThat(qr.name).isEqualTo(LocalizedText("QR code", key = "mautrix-whatsapp:login.flow.qr.name"))
        assertThat(qr.description).isEqualTo(LocalizedText("Scan a QR code", params = mapOf("n" to "2", "who" to "you")))
        assertThat(qr.isSupported).isTrue()
        assertThat(whoami.loginFlows[1].isSupported).isFalse()
        assertThat(whoami.loginFlows[1].requiredCapabilities).containsExactly("webauthn")
        // A capability that only changes how cookies are collected does not make the flow unsupported.
        assertThat(whoami.loginFlows[2].isSupported).isTrue()
        val login = whoami.logins[0]
        assertThat(login.id).isEqualTo("login-1")
        assertThat(login.state).isEqualTo(LoginState.Connected)
        assertThat(login.stateMessage).isEqualTo("Connected")
        assertThat(login.spaceRoomId).isEqualTo(RoomId("!space:example.org"))
        assertThat(login.profile.avatarMxcUrl).isEqualTo("mxc://example.org/avatar")
        assertThat(whoami.logins[1].state).isEqualTo(LoginState.Unknown("SOMETHING_NEW"))
        assertThat(whoami.logins[1].spaceRoomId).isNull()
    }

    @Test
    fun `M_UNRECOGNIZED on v4 falls back to v3, and v3 is remembered`() = io {
        answer(404, BridgeFixtures.error("M_UNRECOGNIZED", "Unrecognized endpoint"))
        answer(200, BridgeFixtures.WHOAMI_V3)
        val whoami = (client.whoami(bridgeUrl) as BridgeResult.Success).value
        assertThat(whoami.networkName).isEqualTo("Signal")
        assertThat(whoami.loginFlows.single().name).isEqualTo(LocalizedText("QR code"))
        assertThat(whoami.loginFlows.single().description).isEqualTo(LocalizedText("Scan a QR code"))
        assertThat(whoami.managementRoomId).isNull()
        assertThat(whoami.logins).isEmpty()
        assertThat(server.takeRequest().pathOnly()).endsWith("/v4/whoami")
        assertThat(server.takeRequest().pathOnly()).endsWith("/v3/whoami")
        assertThat(client.knownVersion(bridgeUrl)).isEqualTo(ApiVersion.V3)

        answer(200, BridgeFixtures.FLOWS_V3)
        val flows = (client.loginFlows(bridgeUrl) as BridgeResult.Success).value
        assertThat(flows.single().name.text).isEqualTo("Password")
        assertThat(server.takeRequest().pathOnly()).endsWith("/v3/login/flows")
    }

    @Test
    fun `a plain 404 without a Matrix error also falls back to v3`() = io {
        answer(404, "404 page not found")
        answer(200, BridgeFixtures.FLOWS_V3)
        assertThat(client.loginFlows(bridgeUrl)).isInstanceOf(BridgeResult.Success::class.java)
        assertThat(server.takeRequest().pathOnly()).endsWith("/v4/login/flows")
        assertThat(server.takeRequest().pathOnly()).endsWith("/v3/login/flows")
    }

    @Test
    fun `M_NOT_FOUND does not fall back`() = io {
        answer(404, BridgeFixtures.error("M_NOT_FOUND", "Login not found"))
        val result = client.startLogin(bridgeUrl, "qr", existingLoginId = "login-9")
        assertThat(result).isEqualTo(BridgeResult.Failure(BridgeError.NotFound("Login not found")))
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(client.knownVersion(bridgeUrl)).isNull()
    }

    @Test
    fun `login flows v4`() = io {
        answer(200, BridgeFixtures.FLOWS_V4)
        val flows = (client.loginFlows(bridgeUrl) as BridgeResult.Success).value
        assertThat(flows.single().id).isEqualTo("password")
        assertThat(flows.single().description?.text).isEqualTo("Log in with a password")
        assertThat(server.takeRequest().pathOnly()).isEqualTo("/bridge/_matrix/provision/v4/login/flows")
    }

    @Test
    fun `start login posts the capabilities and the optional login_id`() = io {
        answer(200, BridgeFixtures.STEP_USER_INPUT_V4)
        client.startLogin(bridgeUrl, "password", existingLoginId = "login-1")
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.pathOnly()).isEqualTo("/bridge/_matrix/provision/v4/login/start/password")
        assertThat(request.requestUrl!!.queryParameter("login_id")).isEqualTo("login-1")
        assertThat(request.requestUrl!!.queryParameter("user_id")).isEqualTo("@user:example.org")
        // M15: the cookie login's web view accepts third-party cookies.
        assertThat(request.body.readUtf8()).isEqualTo("""{"client_capabilities":["webview_third_party_cookies"]}""")
    }

    @Test
    fun `user input step v4 decodes, and submitting it sends txn_id and the values`() = io {
        answer(200, BridgeFixtures.STEP_USER_INPUT_V4)
        val step = (client.startLogin(bridgeUrl, "password") as BridgeResult.Success).value as LoginStep.UserInput
        assertThat(step.loginId).isEqualTo("process-1")
        assertThat(step.instructions?.text).isEqualTo("Enter your details")
        assertThat(step.canCancel).isTrue()
        assertThat(step.fields.map { it.type }).containsExactly(
            InputFieldType.USERNAME, InputFieldType.PASSWORD, InputFieldType.SELECT, InputFieldType.UNKNOWN,
        ).inOrder()
        assertThat(step.fields[0].placeholder?.text).isEqualTo("name")
        assertThat(step.fields[1].minLength).isEqualTo(4)
        assertThat(step.fields[2].options.single()).isEqualTo(SelectOption("sms", LocalizedText("Text message")))
        assertThat(step.fields[3].rawType).isEqualTo("telepathy")
        assertThat(step.fields[3].optional).isTrue()
        server.takeRequest()

        answer(200, BridgeFixtures.STEP_COMPLETE)
        val next = (client.submitUserInput(bridgeUrl, step, mapOf("username" to "name", "password" to "secret")) as BridgeResult.Success).value
        assertThat(next).isInstanceOf(LoginStep.Complete::class.java)
        assertThat((next as LoginStep.Complete).userLoginId).isEqualTo("login-1")
        val request = server.takeRequest()
        assertThat(request.pathOnly()).isEqualTo("/bridge/_matrix/provision/v4/login/step/process-1/fi.mau.dummy.password/user_input")
        assertThat(request.requestUrl!!.queryParameter("txn_id")).isEqualTo("txn-1")
        assertThat(request.requestUrl!!.queryParameter("user_id")).isEqualTo("@user:example.org")
        assertThat(request.body.readUtf8()).isEqualTo("""{"username":"name","password":"secret"}""")
    }

    @Test
    fun `user input step v3 decodes plain strings`() = io {
        answer(404, BridgeFixtures.error("M_UNRECOGNIZED"))
        answer(200, BridgeFixtures.STEP_USER_INPUT_V3)
        val step = (client.startLogin(bridgeUrl, "password") as BridgeResult.Success).value as LoginStep.UserInput
        assertThat(step.instructions).isEqualTo(LocalizedText("Enter your details"))
        assertThat(step.fields[0].description).isEqualTo(LocalizedText("Your name"))
        assertThat(step.fields[0].pattern).isEqualTo("^[a-z]+$")
        assertThat(step.fields[1].options.map { it.value }).containsExactly("sms", "call").inOrder()
        assertThat(step.fields[1].options[0].label).isEqualTo(LocalizedText("sms"))
        assertThat(step.fields[2].type).isEqualTo(InputFieldType.TWO_FACTOR_CODE)
        assertThat(step.fields[2].defaultValue).isEqualTo("000")
        assertThat(step.canCancel).isFalse()
        assertThat(client.knownVersion(bridgeUrl)).isEqualTo(ApiVersion.V3)
    }

    @Test
    fun `display and wait steps decode, and an unknown display type is Unknown`() = io {
        answer(200, BridgeFixtures.STEP_DISPLAY_QR)
        val qr = (client.startLogin(bridgeUrl, "qr") as BridgeResult.Success).value as LoginStep.DisplayAndWait
        assertThat(qr.displayType).isEqualTo(DisplayType.QR)
        assertThat(qr.data).isEqualTo("qr-data")
        assertThat(qr.canCancel).isTrue()

        answer(200, BridgeFixtures.STEP_DISPLAY_UNKNOWN)
        val next = (client.waitForStep(bridgeUrl, qr) as BridgeResult.Success).value as LoginStep.DisplayAndWait
        assertThat(next.displayType).isEqualTo(DisplayType.UNKNOWN)
        assertThat(next.rawDisplayType).isEqualTo("hologram")
        assertThat(next.instructions?.text).isEqualTo("Look at the hologram")
        server.takeRequest()
        val request = server.takeRequest()
        assertThat(request.pathOnly()).isEqualTo("/bridge/_matrix/provision/v4/login/step/process-1/fi.mau.dummy.qr/display_and_wait")
        assertThat(request.requestUrl!!.queryParameter("txn_id")).isEqualTo("txn-2")
        assertThat(request.bodySize).isEqualTo(0)
    }

    @Test
    fun `M15 a Meta-style cookies step decodes completely`() = io {
        answer(200, BridgeFixtures.STEP_COOKIES)
        val step = (client.startLogin(bridgeUrl, "cookies") as BridgeResult.Success).value as LoginStep.Cookies
        assertThat(step.url).isEqualTo("https://login.example.org")
        assertThat(step.userAgent).isEqualTo("Mozilla/5.0 (X11; Linux x86_64) Example/1.0")
        assertThat(step.userAgentHints).containsExactly("desktop")
        assertThat(step.waitForUrlPattern).isEqualTo("^https://example.org/done")
        assertThat(step.extractJs).isEqualTo("1")
        assertThat(step.initJs).isEqualTo("2")
        assertThat(step.hidden).isTrue()
        assertThat(step.jsRequired).isTrue()
        assertThat(step.fields.map { it.id }).containsExactly("c_user", "xs", "token", "redirect", "future").inOrder()
        assertThat(step.fields.map { it.required }).containsExactly(true, true, false, false, false).inOrder()
        assertThat(step.fields[0].pattern).isEqualTo("^[0-9]+$")
        assertThat(step.fields[1].sources.map { it.cookieDomain }).containsExactly(".example.org", "example.net").inOrder()
        assertThat(step.fields[2].sources.single().type).isEqualTo(CookieSourceType.REQUEST_HEADER)
        assertThat(step.fields[2].sources.single().requestUrlRegex).isEqualTo("^https://api\\.example\\.org/")
        assertThat(step.fields[3].sources.single().type).isEqualTo(CookieSourceType.REDIRECT_URL)
        // An unknown source type decodes as UNKNOWN, never as a failure.
        assertThat(step.fields[4].sources.single().type).isEqualTo(CookieSourceType.UNKNOWN)
        assertThat(step.fields[4].sources.single().rawType).isEqualTo("carrier_pigeon")
        assertThat(step.initialCookies).containsExactly(
            InitialCookie(name = "challenge", value = "secret-challenge-value", domain = ".example.org", path = "/checkpoint", secure = true, httpOnly = true),
            // Go's empty path means "/".
            InitialCookie(name = "plain", value = "v", domain = "example.org", path = "/", secure = false, httpOnly = false),
        ).inOrder()
        server.takeRequest()

        answer(200, BridgeFixtures.STEP_COMPLETE)
        assertThat(client.submitCookies(bridgeUrl, step, mapOf("c_user" to "1", "xs" to "2"))).isInstanceOf(BridgeResult.Success::class.java)
        val request = server.takeRequest()
        assertThat(request.pathOnly()).endsWith("/login/step/process-1/fi.mau.dummy.cookies/cookies")
        assertThat(request.requestUrl!!.queryParameter("txn_id")).isEqualTo("txn-4")
        // The keys are the field IDs (mautrix-go's SubmitCookies), not the cookie names.
        assertThat(request.body.readUtf8()).isEqualTo("""{"c_user":"1","xs":"2"}""")
    }

    @Test
    fun `M15 the cookies step's text form shows no initial cookie value and no script`() = io {
        answer(200, BridgeFixtures.STEP_COOKIES)
        val step = (client.startLogin(bridgeUrl, "cookies") as BridgeResult.Success).value as LoginStep.Cookies
        val text = step.toString() + step.initialCookies.toString()
        assertThat(text).doesNotContain("secret-challenge-value")
        assertThat(text).doesNotContain("extractJs=1")
        assertThat(text).contains("initialCookies=2")
        val dto = BridgeJson.decodeFromString(LoginStepDto.serializer(), BridgeFixtures.STEP_COOKIES)
        assertThat(dto.toString()).doesNotContain("secret-challenge-value")
    }

    @Test
    fun `M15 local storage, body-only, null and old-shape cookie steps decode without failing`() = io {
        answer(200, BridgeFixtures.STEP_COOKIES_LOCAL_STORAGE)
        val storage = (client.startLogin(bridgeUrl, "localstorage") as BridgeResult.Success).value as LoginStep.Cookies
        assertThat(storage.fields.map { it.id to it.sources.single().type })
            .containsExactly("username" to CookieSourceType.LOCAL_STORAGE, "password" to CookieSourceType.LOCAL_STORAGE).inOrder()
        assertThat(storage.initialCookies).isEmpty()
        assertThat(storage.jsRequired).isFalse()

        answer(200, BridgeFixtures.STEP_COOKIES_BODY_ONLY)
        val body = (client.startLogin(bridgeUrl, "body") as BridgeResult.Success).value as LoginStep.Cookies
        // The null source and the null field are dropped; a field with no sources is dropped.
        assertThat(body.fields.map { it.id }).containsExactly("session")
        assertThat(body.fields.single().sources.single().type).isEqualTo(CookieSourceType.REQUEST_BODY)

        answer(200, BridgeFixtures.STEP_COOKIES_OLD_SHAPE)
        val old = (client.startLogin(bridgeUrl, "old") as BridgeResult.Success).value as LoginStep.Cookies
        assertThat(old.fields).isEmpty()

        answer(200, BridgeFixtures.STEP_COOKIES_NULL_FIELDS)
        val nil = (client.startLogin(bridgeUrl, "nil") as BridgeResult.Success).value as LoginStep.Cookies
        assertThat(nil.fields).isEmpty()
    }

    @Test
    fun `M15 starting a login announces the third-party cookie capability`() = io {
        answer(200, BridgeFixtures.STEP_COOKIES_LOCAL_STORAGE)
        client.startLogin(bridgeUrl, "localstorage")
        val request = server.takeRequest()
        assertThat(request.body.readUtf8()).isEqualTo("""{"client_capabilities":["webview_third_party_cookies"]}""")
    }

    @Test
    fun `client_http, webauthn and unknown steps are Unsupported and do not throw`() = io {
        for ((body, type) in listOf(
            BridgeFixtures.STEP_CLIENT_HTTP to "client_http",
            BridgeFixtures.STEP_WEBAUTHN to "webauthn",
            BridgeFixtures.STEP_UNKNOWN to "teleport",
        )) {
            answer(200, body)
            val step = (client.startLogin(bridgeUrl, "x") as BridgeResult.Success).value
            assertThat(step).isInstanceOf(LoginStep.Unsupported::class.java)
            assertThat((step as LoginStep.Unsupported).type).isEqualTo(type)
        }
    }

    @Test
    fun `logins, cancel login, cancel step and logout use their paths`() = io {
        answer(200, """{"login_ids": ["login-1", "login-2"]}""")
        assertThat((client.logins(bridgeUrl) as BridgeResult.Success).value).containsExactly("login-1", "login-2").inOrder()
        assertThat(server.takeRequest().pathOnly()).isEqualTo("/bridge/_matrix/provision/v3/logins")

        answer(200)
        assertThat(client.cancelLogin(bridgeUrl, "process-1")).isEqualTo(BridgeResult.Success(Unit))
        server.takeRequest().let {
            assertThat(it.method).isEqualTo("POST")
            assertThat(it.pathOnly()).isEqualTo("/bridge/_matrix/provision/v3/login/cancel/process-1")
        }

        answer(200, BridgeFixtures.STEP_DISPLAY_QR)
        val step = (client.startLogin(bridgeUrl, "qr") as BridgeResult.Success).value
        server.takeRequest()
        answer(200, BridgeFixtures.STEP_USER_INPUT_V4)
        // Cancelling a step goes back one step: the bridge answers with the step to show now.
        val previous = (client.cancelStep(bridgeUrl, step) as BridgeResult.Success).value
        assertThat(previous).isInstanceOf(LoginStep.UserInput::class.java)
        server.takeRequest().let {
            assertThat(it.method).isEqualTo("POST")
            assertThat(it.pathOnly()).isEqualTo("/bridge/_matrix/provision/v4/login/step/process-1/fi.mau.dummy.qr/cancel")
            assertThat(it.requestUrl!!.queryParameter("txn_id")).isEqualTo("txn-2")
        }

        answer(200)
        assertThat(client.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Success(Unit))
        server.takeRequest().let {
            assertThat(it.pathOnly()).isEqualTo("/bridge/_matrix/provision/v3/logout/all")
            assertThat(it.requestUrl!!.queryParameter("user_id")).isEqualTo("@user:example.org")
            assertThat(it.getHeader("Authorization")).isEqualTo("Bearer token-1")
        }
    }

    @Test
    fun `IDs in paths are escaped`() = io {
        answer(200)
        client.logout(bridgeUrl, "a/b?c")
        assertThat(server.takeRequest().pathOnly()).isEqualTo("/bridge/_matrix/provision/v3/logout/a%2Fb%3Fc")
    }

    @Test
    fun `a bridge URL at the host root works`() = io {
        val root = server.url("/").toString()
        answer(200)
        client.logout(root, "all")
        assertThat(server.takeRequest().pathOnly()).isEqualTo("/_matrix/provision/v3/logout/all")
    }

    @Test
    fun `each error kind is mapped`() = io {
        val cases = listOf(
            Triple(401, BridgeFixtures.error("M_MISSING_TOKEN"), BridgeError.Unauthorised),
            Triple(403, BridgeFixtures.error("M_FORBIDDEN", "no"), BridgeError.NotAllowed("no")),
            Triple(404, BridgeFixtures.error("M_NOT_FOUND", "gone"), BridgeError.NotFound("gone")),
            Triple(400, BridgeFixtures.error("M_BAD_STATE", "bad"), BridgeError.BadStep("M_BAD_STATE", "bad")),
            Triple(400, BridgeFixtures.error("M_NOT_JSON", "bad"), BridgeError.BadStep("M_NOT_JSON", "bad")),
            Triple(400, BridgeFixtures.error("FI.MAU.BRIDGE.MISSING_CLIENT_CAPABILITY", "cap"), BridgeError.MissingCapability("cap")),
            Triple(500, BridgeFixtures.error("M_UNKNOWN", "boom"), BridgeError.ServerError(500, "M_UNKNOWN", "boom")),
            Triple(502, "<html>bad gateway</html>", BridgeError.ServerError(502, null, null)),
        )
        for ((code, body, expected) in cases) {
            answer(code, body)
            // logout is v3 only, so no fallback is involved.
            assertThat(client.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Failure(expected))
        }
    }

    @Test
    fun `M_UNRECOGNIZED on both versions is not supported`() = io {
        answer(404, BridgeFixtures.error("M_UNRECOGNIZED"))
        answer(404, BridgeFixtures.error("M_UNRECOGNIZED"))
        assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.NotSupported))
        assertThat(client.knownVersion(bridgeUrl)).isNull()
    }

    @Test
    fun `a malformed success answer is MalformedAnswer`() = io {
        answer(200, "not json")
        assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
        answer(200, """{"logins": "wrong type"}""")
        assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
    }

    @Test
    fun `a whoami answer without its required parts is MalformedAnswer, not an empty bridge`() = io {
        val bad = listOf(
            "{}",
            """{"network": {"network_id": "x"}, "login_flows": [], "bridge_bot": "@bot:example.org"}""",
            """{"network": {"network_id": "x"}, "login_flows": [], "bridge_bot": "", "logins": []}""",
            """{"network": null, "login_flows": [], "bridge_bot": "@bot:example.org", "logins": []}""",
            """{"network": {"network_id": "x"}, "login_flows": [], "bridge_bot": "@bot:example.org", "logins": [{"name": "no id"}]}""",
        )
        for (body in bad) {
            answer(200, body)
            assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
            // A malformed answer must not settle the API version.
            assertThat(client.knownVersion(bridgeUrl)).isNull()
        }
    }

    @Test
    fun `a whoami answer with invalid Matrix IDs is MalformedAnswer, so saved data is kept`() = io {
        val base = BridgeFixtures.WHOAMI_V4
        val bad = listOf(
            base.replace("\"@whatsappbot:example.org\"", "\"not-a-user-id\""),
            base.replace("\"!management:example.org\"", "\"not-a-room\""),
            base.replace("\"!space:example.org\"", "\"not-a-space\""),
        )
        for (body in bad) {
            assertThat(body).isNotEqualTo(base)
            answer(200, body)
            assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
        }
        // An empty or missing management room or space is fine.
        answer(200, base.replace("\"!management:example.org\"", "\"\""))
        assertThat(client.whoami(bridgeUrl)).isInstanceOf(BridgeResult.Success::class.java)
    }

    @Test
    fun `an empty answer to login flows or logins is MalformedAnswer, not an empty list`() = io {
        for (body in listOf("{}", """{"flows": [{"name": {"text": "no id"}}]}""", """{"flows": [{"id": "", "name": {"text": "blank"}}]}""")) {
            answer(200, body)
            assertThat(client.loginFlows(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
            assertThat(client.knownVersion(bridgeUrl)).isNull()
        }
        for (body in listOf("{}", """{"login_ids": ["", "login-1"]}""")) {
            answer(200, body)
            assertThat(client.logins(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
        }
    }

    @Test
    fun `the remembered version does not depend on a trailing slash`() = io {
        answer(200, BridgeFixtures.WHOAMI_V4)
        client.whoami(bridgeUrl)
        assertThat(client.knownVersion("$bridgeUrl/")).isEqualTo(ApiVersion.V4)
    }

    @Test
    fun `a proxy giving up on a long wait means TimedOut, to call again`() = io {
        answer(200, BridgeFixtures.STEP_DISPLAY_QR)
        val step = (client.startLogin(bridgeUrl, "qr") as BridgeResult.Success).value as LoginStep.DisplayAndWait
        answer(504, "<html>gateway timeout</html>")
        assertThat(client.waitForStep(bridgeUrl, step)).isEqualTo(BridgeResult.Failure(BridgeError.TimedOut))
        // OkHttp itself retries a 408 once, so give it two.
        answer(408, "<html>request timeout</html>")
        answer(408, "<html>request timeout</html>")
        assertThat(client.waitForStep(bridgeUrl, step)).isEqualTo(BridgeResult.Failure(BridgeError.TimedOut))
        // An ordinary call keeps the server error.
        answer(504, "<html>gateway timeout</html>")
        assertThat(client.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Failure(BridgeError.ServerError(504, null, null)))
    }

    @Test
    fun `a complete step does not print the login ID`() = io {
        answer(200, BridgeFixtures.STEP_COMPLETE.replace("\"login-1\"", "\"+10000000000\""))
        val step = (client.startLogin(bridgeUrl, "x") as BridgeResult.Success).value
        assertThat((step as LoginStep.Complete).userLoginId).isEqualTo("+10000000000")
        assertThat(step.toString()).doesNotContain("+10000000000")
    }

    @Test
    fun `a login step without its IDs or type is MalformedAnswer`() = io {
        val bad = listOf(
            "{}",
            """{"login_id": "process-1", "type": "complete"}""",
            """{"login_id": "", "type": "complete", "step_id": "s"}""",
            """{"login_id": "process-1", "type": " ", "step_id": "s"}""",
        )
        for (body in bad) {
            answer(200, body)
            assertThat(client.startLogin(bridgeUrl, "x")).isEqualTo(BridgeResult.Failure(BridgeError.MalformedAnswer))
            assertThat(client.knownVersion(bridgeUrl)).isNull()
        }
    }

    @Test
    fun `only bridges that discovery listed in this run get the token`() = io {
        val discovered = DiscoveredBridges()
        val guarded = ProvisioningClient(
            userId = userId,
            tokens = { "token-1" },
            httpClient = OkHttpClient(),
            waitHttpClient = OkHttpClient(),
            allowCleartext = true,
            isDiscovered = discovered::contains,
        )
        // Nothing discovered yet, for example a bridge URL from the saved file on a cold start.
        assertThat(guarded.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        discovered.update(DiscoveryResult.Found(listOf(bridgeUrl)))
        answer(200)
        assertThat(guarded.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Success(Unit))
        // Another URL, even an https one, is refused.
        assertThat(guarded.logout("https://elsewhere.example.org", "all")).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        // A failed discovery keeps what this run learnt; a clean "none published" removes it.
        discovered.update(DiscoveryResult.CouldNotAsk)
        answer(200)
        assertThat(guarded.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Success(Unit))
        discovered.update(DiscoveryResult.NonePublished)
        assertThat(guarded.logout(bridgeUrl, "all")).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `the probe for an address typed in by hand needs no listing, but only ever uses https`() = io {
        val guarded = ProvisioningClient(
            userId = userId,
            tokens = { "token-1" },
            httpClient = deriveBridgeHttpClient(OkHttpClient(), keepInterceptor = { false }, timeoutSeconds = 2),
            waitHttpClient = OkHttpClient(),
            // Even a debug build, which allows http for listed bridges, probes only https.
            allowCleartext = true,
            isDiscovered = { false },
        )
        // http: refused before anything is sent.
        assertThat(guarded.probeWhoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        assertThat(server.requestCount).isEqualTo(0)
        // Unsafe forms are still refused.
        assertThat(guarded.probeWhoami("https://user:pass@bridges.example.org")).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        // An https address that is not listed is really asked, unlike whoami(). Nothing listens on port 1 here, so the
        // attempt fails, whether refused or timed out; what matters is that it was not refused before sending.
        assertThat(guarded.whoami("https://127.0.0.1:1")).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        assertThat(guarded.probeWhoami("https://127.0.0.1:1")).isNotEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
    }

    @Test
    fun `a bridge URL with spaces around it is used as discovery keeps it`() = io {
        answer(200)
        assertThat(client.logout(" $bridgeUrl/ ", "all")).isEqualTo(BridgeResult.Success(Unit))
        assertThat(server.takeRequest().pathOnly()).isEqualTo("/bridge/_matrix/provision/v3/logout/all")
    }

    @Test
    fun `every endpoint sends user_id and the token`() = io {
        answer(200, BridgeFixtures.STEP_USER_INPUT_V4)
        val input = (client.startLogin(bridgeUrl, "password") as BridgeResult.Success).value as LoginStep.UserInput
        answer(200, BridgeFixtures.STEP_DISPLAY_QR)
        val display = (client.submitUserInput(bridgeUrl, input, mapOf("username" to "name")) as BridgeResult.Success).value as LoginStep.DisplayAndWait
        answer(200, BridgeFixtures.STEP_COOKIES)
        val cookies = (client.waitForStep(bridgeUrl, display) as BridgeResult.Success).value as LoginStep.Cookies
        answer(200, BridgeFixtures.STEP_COMPLETE)
        client.submitCookies(bridgeUrl, cookies, mapOf("session" to "x"))
        answer(200, BridgeFixtures.STEP_USER_INPUT_V4)
        client.cancelStep(bridgeUrl, cookies)
        answer(200, BridgeFixtures.WHOAMI_V4)
        client.whoami(bridgeUrl)
        answer(200, BridgeFixtures.FLOWS_V4)
        client.loginFlows(bridgeUrl)
        answer(200, """{"login_ids": []}""")
        client.logins(bridgeUrl)
        answer(200)
        client.cancelLogin(bridgeUrl, "process-1")
        answer(200)
        client.logout(bridgeUrl, "login-1")
        assertThat(server.requestCount).isEqualTo(10)
        repeat(10) {
            val request = server.takeRequest()
            assertThat(request.requestUrl!!.queryParameter("user_id")).isEqualTo("@user:example.org")
            assertThat(request.getHeader("Authorization")).isEqualTo("Bearer token-1")
        }
    }

    @Test
    fun `unsafe bridge URLs and IDs are refused before anything is sent`() = io {
        val host = server.url("/").host
        val port = server.url("/").port
        val badUrls = listOf(
            "http://user:secret@$host:$port/bridge",
            "$bridgeUrl?x=1",
            "$bridgeUrl#x",
            "http://$host:$port/bridge/../admin",
            "ftp://$host:$port/bridge",
            "not a url",
        )
        for (url in badUrls) {
            assertThat(client.whoami(url)).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        }
        for (id in listOf("", ".", "..", "%2e%2E", " ")) {
            assertThat(client.logout(bridgeUrl, id)).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
            assertThat(client.cancelLogin(bridgeUrl, id)).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        }
        assertThat(server.requestCount).isEqualTo(0)
        assertThat(tokenReads).isEqualTo(0)
    }

    @Test
    fun `cleartext is refused when it is not allowed`() = io {
        val strict = ProvisioningClient(
            userId = userId,
            tokens = { "token-1" },
            httpClient = OkHttpClient(),
            waitHttpClient = OkHttpClient(),
            allowCleartext = false,
            isDiscovered = { true },
        )
        assertThat(strict.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `a redirect is not followed, so the token never reaches another host`() = io {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setResponseCode(200).setBody(BridgeFixtures.WHOAMI_V4))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/steal").toString()))
            assertThat(client.whoami(bridgeUrl)).isInstanceOf(BridgeResult.Failure::class.java)
            assertThat(server.requestCount).isEqualTo(1)
            assertThat(other.requestCount).isEqualTo(0)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `a blank token, or one that cannot be a header, is Unauthorised without a call`() = io {
        for (token in listOf("", "   ", "bad\ntoken")) {
            tokens.clear()
            tokens.add(token)
            assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.Unauthorised))
        }
        val throwing = ProvisioningClient(
            userId = userId,
            tokens = { error("store not ready") },
            httpClient = OkHttpClient(),
            waitHttpClient = OkHttpClient(),
            allowCleartext = true,
            isDiscovered = { true },
        )
        assertThat(throwing.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.Unauthorised))
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `logs never hold the token, the user ID, login data or step data`() = io {
        val lines = java.util.Collections.synchronizedList(mutableListOf<String>())
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                lines += message
                t?.let { lines += it.toString() }
            }
        }
        Timber.plant(tree)
        try {
            tokens.clear()
            tokens.addAll(listOf("secret-token-1", "secret-token-2"))
            answer(401, BridgeFixtures.error("M_UNKNOWN_TOKEN", "secret-token-1 is unknown"))
            answer(200, BridgeFixtures.WHOAMI_V4)
            val whoami = (client.whoami(bridgeUrl) as BridgeResult.Success).value
            // The redacting toString of the models, as a log line would use it.
            whoami.logins.forEach { Timber.tag("test").d("login $it, profile ${it.profile}") }
            answer(500, BridgeFixtures.error("M_UNKNOWN", "+10000000000"))
            // A WhatsApp login ID is a phone number, and it is in the path.
            client.logout(bridgeUrl, "+10000000000")
            answer(200, "not json +10000000000")
            client.whoami(bridgeUrl)
            answer(200, BridgeFixtures.STEP_DISPLAY_QR)
            val step = (client.startLogin(bridgeUrl, "qr") as BridgeResult.Success).value
            Timber.tag("test").d("step $step")
            client.whoami("http://user:secret@example.org/bridge")
            server.shutdown()
            client.logout(bridgeUrl, "+10000000000")
        } finally {
            Timber.uprootAll()
        }
        // The test must have seen something, or it proves nothing.
        assertThat(lines).isNotEmpty()
        val forbidden = listOf("secret", "token-", "@user:example.org", "+10000000000", "qr-data", "Test Login", "Test User")
        for (line in lines) {
            for (word in forbidden) assertThat(line).doesNotContain(word)
        }
    }

    @Test
    fun `a flow that needs a capability Stonechat lacks is unsupported, unless it is known to be harmless`() = io {
        answer(
            200,
            """{"flows": [
              {"id": "a", "name": {"text": "A"}, "required_client_capabilities": ["webview_third_party_cookies"]},
              {"id": "b", "name": {"text": "B"}, "required_client_capabilities": ["some_future_capability"]},
              {"id": "c", "name": {"text": "C"}}
            ]}""",
        )
        val flows = (client.loginFlows(bridgeUrl) as BridgeResult.Success).value
        assertThat(flows.map { it.id to it.isSupported }).containsExactly("a" to true, "b" to false, "c" to true).inOrder()
    }

    @Test
    fun `M_UNKNOWN_TOKEN reads the token again and retries once`() = io {
        tokens.clear()
        tokens.addAll(listOf("old-token", "new-token"))
        answer(401, BridgeFixtures.error("M_UNKNOWN_TOKEN"))
        answer(200, """{"login_ids": []}""")
        assertThat(client.logins(bridgeUrl)).isEqualTo(BridgeResult.Success(emptyList<String>()))
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer old-token")
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer new-token")
    }

    @Test
    fun `M_UNKNOWN_TOKEN twice is Unauthorised`() = io {
        answer(401, BridgeFixtures.error("M_UNKNOWN_TOKEN"))
        answer(401, BridgeFixtures.error("M_UNKNOWN_TOKEN"))
        assertThat(client.logins(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.Unauthorised))
        assertThat(server.requestCount).isEqualTo(2)
        assertThat(tokenReads).isEqualTo(2)
    }

    @Test
    fun `no token means Unauthorised without a call`() = io {
        tokens.clear()
        assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.Unauthorised))
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `an unreachable bridge is Unreachable`() = io {
        server.shutdown()
        assertThat(client.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.Unreachable))
    }

    @Test
    fun `a slow ordinary call times out`() = io {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertThat(client.logins(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.TimedOut))
    }

    @Test
    fun `M12 a form submit runs on the wait client, and a proxy's 504 means TimedOut, to repeat`() = io {
        answer(200, BridgeFixtures.STEP_USER_INPUT_V4)
        val step = (client.startLogin(bridgeUrl, "password") as BridgeResult.Success).value as LoginStep.UserInput
        // In this test the wait client gives up after 1 s and the ordinary one after 2 s: an answer after 1.5 s is a
        // timeout only on the wait client.
        server.enqueue(MockResponse().setResponseCode(200).setBody(BridgeFixtures.STEP_COMPLETE).setHeadersDelay(1_500, TimeUnit.MILLISECONDS))
        assertThat(client.submitUserInput(bridgeUrl, step, mapOf("username" to "name"))).isEqualTo(BridgeResult.Failure(BridgeError.TimedOut))
        answer(504, "<html>gateway timeout</html>")
        assertThat(client.submitUserInput(bridgeUrl, step, mapOf("username" to "name"))).isEqualTo(BridgeResult.Failure(BridgeError.TimedOut))
        // An error with an errcode is the bridge's answer, not a timeout.
        answer(500, BridgeFixtures.error("M_UNKNOWN", "Internal error in login step"))
        assertThat(client.submitUserInput(bridgeUrl, step, mapOf("username" to "name")))
            .isEqualTo(BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "Internal error in login step")))
    }

    @Test
    fun `display and wait that gets no answer in time is TimedOut, to try again`() = io {
        answer(200, BridgeFixtures.STEP_DISPLAY_QR)
        val step = (client.startLogin(bridgeUrl, "qr") as BridgeResult.Success).value as LoginStep.DisplayAndWait
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertThat(client.waitForStep(bridgeUrl, step)).isEqualTo(BridgeResult.Failure(BridgeError.TimedOut))
    }

    @Test
    fun `waiting can be cancelled`() = runBlocking {
        answer(200, BridgeFixtures.STEP_DISPLAY_QR)
        val step = withContext(Dispatchers.IO) { (client.startLogin(bridgeUrl, "qr") as BridgeResult.Success).value as LoginStep.DisplayAndWait }
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val waiting = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) { client.waitForStep(bridgeUrl, step) }
        withContext(Dispatchers.IO) { server.takeRequest(5, TimeUnit.SECONDS) }
        server.takeRequest(5, TimeUnit.SECONDS)
        waiting.cancel()
        withTimeout(500) { waiting.join() }
        assertThat(waiting.isCancelled).isTrue()
    }

    @Test
    fun `the derived client keeps only the interceptors it is told to keep`() {
        val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BODY }
        val userAgent = Interceptor { chain -> chain.proceed(chain.request()) }
        val network = Interceptor { chain -> chain.proceed(chain.request()) }
        val app = OkHttpClient.Builder().addInterceptor(userAgent).addInterceptor(logging).addNetworkInterceptor(network).build()
        val derived = deriveBridgeHttpClient(app, keepInterceptor = { it === userAgent })
        assertThat(derived.interceptors).containsExactly(userAgent)
        assertThat(derived.networkInterceptors).isEmpty()
        assertThat(derived.followRedirects).isFalse()
        assertThat(derived.followSslRedirects).isFalse()
        assertThat(derived.cache).isNull()
        assertThat(derived.cookieJar).isSameInstanceAs(CookieJar.NO_COOKIES)
        assertThat(derived.authenticator).isSameInstanceAs(Authenticator.NONE)
        val call = derived.newCall(Request.Builder().url("https://example.org").build())
        assertThat(derived.eventListenerFactory.create(call)).isSameInstanceAs(EventListener.NONE)
        // The app's client is not changed.
        assertThat(app.interceptors).containsExactly(userAgent, logging).inOrder()
    }
}
