/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.metadata.withReleaseBehavior
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import timber.log.Timber
import java.util.Collections
import java.util.concurrent.TimeUnit

// Uses runBlocking rather than runTest: these tests wait on real sockets.
class HomeserverStateClientTest {
    private lateinit var server: MockWebServer
    private var tokenReads = 0
    private val room = RoomId("!abc/def:example.org")
    private val http = deriveBridgeHttpClient(OkHttpClient(), keepInterceptor = { false }, timeoutSeconds = 2)

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(
        homeserver: String? = server.url("/").toString(),
        token: String? = "secret-token",
        allowCleartext: Boolean = true,
        maxBytes: Long = MAX_STATE_ANSWER_BYTES,
        tokens: (() -> String?)? = null,
    ) = HomeserverStateClient(
        homeserverUrl = homeserver,
        tokens = {
            tokenReads++
            if (tokens != null) tokens() else token
        },
        httpClient = http,
        allowCleartext = allowCleartext,
        maxAnswerBytes = maxBytes,
    )

    private fun io(block: suspend () -> Unit) = runBlocking { withContext(Dispatchers.IO) { block() } }

    private val stateBody = """[
        {"type":"m.room.create","state_key":"","sender":"@whatsappbot:example.org","content":{}},
        {"type":"m.room.member","state_key":"@user:example.org","sender":"@user:example.org","content":{"membership":"join"}},
        ${BridgeInfoFixtures.event()},
        ${BridgeInfoFixtures.event(type = LEGACY_BRIDGE_INFO_TYPE)}
    ]"""

    @Test
    fun `asks the room's state on the homeserver with the token, and keeps only the bridge info`() = io {
        server.enqueue(MockResponse().setResponseCode(200).setBody(stateBody))
        val answer = client().bridgeInfoEvents(room)
        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertThat(request.method).isEqualTo("GET")
        // The room ID is one path segment: its slash is encoded.
        assertThat(request.requestUrl!!.encodedPath).isEqualTo("/_matrix/client/v3/rooms/!abc%2Fdef:example.org/state")
        assertThat(request.requestUrl!!.query).isNull()
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer secret-token")
        assertThat(tokenReads).isEqualTo(1)
        val events = (answer as StateAnswer.Events).events
        assertThat(events.map { it["type"].toString().trim('"') }).containsExactly(BRIDGE_INFO_TYPE, LEGACY_BRIDGE_INFO_TYPE)
    }

    @Test
    fun `a homeserver URL with a path keeps it`() = io {
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        client(homeserver = server.url("/matrix/").toString()).bridgeInfoEvents(room)
        assertThat(server.takeRequest().requestUrl!!.encodedPath).isEqualTo("/matrix/_matrix/client/v3/rooms/!abc%2Fdef:example.org/state")
    }

    @Test
    fun `a redirect is not followed`() = io {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere")))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        val answer = client().bridgeInfoEvents(room)
        assertThat(answer).isEqualTo(StateAnswer.Failed(302))
        assertThat(server.requestCount).isEqualTo(1)
    }

    @Test
    fun `a redirect to another host is not followed either, so the token never reaches it`() = io {
        val other = MockWebServer().apply { start() }
        try {
            other.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
            server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", other.url("/_matrix/client/v3/rooms/x/state")))
            assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.Failed(307))
            assertThat(other.requestCount).isEqualTo(0)
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `room IDs with path, query and fragment characters stay one path segment`() = io {
        val ids = listOf("!a/../../x:example.org", "!a%2Fb:example.org", "!a?x=1:example.org", "!a#frag:example.org", "!üñî:example.org")
        ids.forEach { server.enqueue(MockResponse().setResponseCode(200).setBody("[]")) }
        ids.forEach { id ->
            assertThat(client().bridgeInfoEvents(RoomId(id))).isEqualTo(StateAnswer.Events(emptyList()))
            val url = server.takeRequest(1, TimeUnit.SECONDS)!!.requestUrl!!
            assertThat(url.pathSegments).hasSize(6)
            assertThat(url.pathSegments[4]).isEqualTo(id)
            assertThat(url.pathSegments.last()).isEqualTo("state")
            assertThat(url.query).isNull()
            assertThat(url.fragment).isNull()
        }
    }

    @Test
    fun `a room ID that is not one is refused without a request, also in release builds`() = io {
        // RoomId checks its format only in debug builds, so make them as a release build would.
        val ids = mutableListOf<RoomId>()
        withReleaseBehavior { listOf("..", ".", "", "%2e%2e", "not-a-room").forEach { ids += RoomId(it) } }
        ids.forEach { id -> assertThat(client().bridgeInfoEvents(id)).isEqualTo(StateAnswer.Refused) }
        assertThat(server.requestCount).isEqualTo(0)
        assertThat(tokenReads).isEqualTo(0)
    }

    @Test
    fun `a blank token, a token that is not a header value, or a token store that throws sends nothing`() = io {
        assertThat(client(token = "   ").bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(client(token = "").bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        listOf("secret\ntoken", "secret\rtoken", "secret\u0000token", "secrét").forEach { bad ->
            assertThat(client(token = bad).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        }
        assertThat(client(tokens = { error("store broken") }).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `401 M_UNKNOWN_TOKEN reads the token again and tries once more`() = io {
        var reads = 0
        val rotating = client(tokens = { if (++reads == 1) "old-token" else "new-token" })
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errcode":"M_UNKNOWN_TOKEN"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(stateBody))
        assertThat(rotating.bridgeInfoEvents(room)).isInstanceOf(StateAnswer.Events::class.java)
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer old-token")
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer new-token")

        // Only once: a second 401 is a failure.
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errcode":"M_UNKNOWN_TOKEN"}"""))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errcode":"M_UNKNOWN_TOKEN"}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.Failed(401))
        // Another 401 is not retried.
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errcode":"M_MISSING_TOKEN"}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.Failed(401))
        assertThat(server.requestCount).isEqualTo(5)
    }

    @Test
    fun `an answer over the cap is given up`() = io {
        server.enqueue(MockResponse().setResponseCode(200).setBody("[" + " ".repeat(5_000) + "]"))
        assertThat(client(maxBytes = 1_000).bridgeInfoEvents(room)).isEqualTo(StateAnswer.TooLarge)
    }

    @Test
    fun `429 carries retry_after_ms`() = io {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"errcode":"M_LIMIT_EXCEEDED","retry_after_ms":1234}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.RateLimited(1234))
        server.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.RateLimited(null))
        // Second M7 audit: the Retry-After header (seconds) wins over the body; a date or junk falls back to the body.
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "7").setBody("""{"retry_after_ms":1234}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.RateLimited(7_000))
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "Wed, 21 Oct 2026 07:28:00 GMT").setBody("{}"))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.RateLimited(null))
        server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "-3").setBody("""{"retry_after_ms":1234}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.RateLimited(1234))
    }

    @Test
    fun `403 and 404 mean the state cannot be read`() = io {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"errcode":"M_FORBIDDEN"}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotReadable)
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotReadable)
    }

    @Test
    fun `5xx and bodies that are not a list fail`() = io {
        server.enqueue(MockResponse().setResponseCode(502))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.Failed(502))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"not":"a list"}"""))
        assertThat(client().bridgeInfoEvents(room)).isEqualTo(StateAnswer.Failed(200))
    }

    @Test
    fun `nothing is sent without a token, over cleartext in a release build, or to a URL with user info`() = io {
        assertThat(client(token = null).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(client(allowCleartext = false).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        val withUser = server.url("/").newBuilder().username("someone").build().toString()
        assertThat(client(homeserver = withUser).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        val withPassword = server.url("/").newBuilder().username("someone").password("pw").build().toString()
        assertThat(client(homeserver = withPassword).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(client(homeserver = server.url("/?x=1").toString()).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(client(homeserver = server.url("/").toString() + "#frag").bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(client(homeserver = null).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `logs never hold the token, the room ID or the state`() = io {
        val lines = Collections.synchronizedList(mutableListOf<String>())
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                lines += message
                t?.let { lines += it.toString() }
            }
        }
        Timber.plant(tree)
        try {
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errcode":"M_UNKNOWN_TOKEN","error":"secret-token"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody(stateBody))
            client().bridgeInfoEvents(room)
            server.enqueue(MockResponse().setResponseCode(500).setBody(stateBody))
            client().bridgeInfoEvents(room)
            client(token = "secret-token\n").bridgeInfoEvents(room)
            client(tokens = { error("secret-token") }).bridgeInfoEvents(room)
        } finally {
            Timber.uproot(tree)
        }
        assertThat(lines).isNotEmpty()
        lines.forEach { line ->
            assertThat(line).doesNotContain("secret-token")
            assertThat(line).doesNotContain("abc")
            assertThat(line).doesNotContain("whatsapp")
        }
    }
}
