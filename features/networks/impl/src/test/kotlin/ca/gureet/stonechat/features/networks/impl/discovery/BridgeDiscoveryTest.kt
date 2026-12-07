/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.discovery

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class BridgeDiscoveryTest {
    private lateinit var first: MockWebServer
    private lateinit var second: MockWebServer
    private val discovery = BridgeDiscovery(OkHttpClient(), allowCleartext = false, timeoutSeconds = 2)

    @Before
    fun setUp() {
        first = MockWebServer().apply { start() }
        second = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        first.shutdown()
        second.shutdown()
    }

    private fun MockWebServer.wellKnown(): HttpUrl = url("/.well-known/matrix/mautrix")

    private fun MockWebServer.answer(code: Int, body: String = "") = enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test
    fun `a valid list is returned`() = runTest {
        first.answer(200, """{"fi.mau.bridges": ["https://bridges.example.org/whatsapp", "https://bridges.example.org/signal/"]}""")
        val result = discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))
        assertThat(result).isEqualTo(
            DiscoveryResult.Found(listOf("https://bridges.example.org/whatsapp", "https://bridges.example.org/signal"))
        )
        assertThat(first.takeRequest().path).isEqualTo("/.well-known/matrix/mautrix")
        assertThat(second.requestCount).isEqualTo(0)
    }

    @Test
    fun `no auth header is sent`() = runTest {
        first.answer(200, """{"fi.mau.bridges": ["https://bridges.example.org/a"]}""")
        discovery.discoverAt(listOf(first.wellKnown()))
        assertThat(first.takeRequest().getHeader("Authorization")).isNull()
    }

    @Test
    fun `an empty list in both places means none published`() = runTest {
        first.answer(200, """{"fi.mau.bridges": []}""")
        second.answer(200, """{}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.NonePublished)
    }

    @Test
    fun `a missing file means none published`() = runTest {
        first.answer(404, """{"errcode": "M_NOT_FOUND"}""")
        second.answer(404)
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.NonePublished)
    }

    @Test
    fun `a list of the wrong type means none published`() = runTest {
        first.answer(200, """{"fi.mau.bridges": "https://bridges.example.org/a"}""")
        second.answer(200, """{"fi.mau.bridges": {"a": 1}}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.NonePublished)
    }

    @Test
    fun `a page that is not JSON means could not ask, so known bridges are kept`() = runTest {
        // A captive portal or a proxy error page answers 200 with HTML.
        first.answer(200, "<html>not json</html>")
        second.answer(404)
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `rate limits, timeouts and redirects mean could not ask`() = runTest {
        first.answer(429)
        second.answer(404)
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
        // OkHttp itself retries a 408 once, so give it two.
        first.answer(408)
        first.answer(408)
        second.answer(404)
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
        val before = second.requestCount
        first.enqueue(MockResponse().setResponseCode(302).setHeader("Location", second.url("/elsewhere")))
        assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
        assertThat(second.requestCount).isEqualTo(before)
    }

    @Test
    fun `an over-sized answer means could not ask`() = runTest {
        first.answer(200, """{"fi.mau.bridges": ["""" + "a".repeat(70_000) + """"]}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `401, 403 and 407 from a proxy or firewall mean could not ask, 410 means none published`() = runTest {
        for (code in listOf(401, 403, 407, 400)) {
            first.answer(code)
            assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
        }
        first.answer(410)
        assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.NonePublished)
    }

    @Test
    fun `discovery records the bridges it found for the client`() = runTest {
        val discovered = DiscoveredBridges()
        val recording = BridgeDiscovery(OkHttpClient(), allowCleartext = false, timeoutSeconds = 2, discovered = discovered)
        first.answer(200, """{"fi.mau.bridges": ["https://bridges.example.org/a/"]}""")
        recording.discoverAt(listOf(first.wellKnown()))
        assertThat(discovered.contains("https://bridges.example.org/a")).isTrue()
        first.answer(503)
        recording.discoverAt(listOf(first.wellKnown()))
        assertThat(discovered.contains("https://bridges.example.org/a")).isTrue()
        first.answer(404)
        recording.discoverAt(listOf(first.wellKnown()))
        assertThat(discovered.contains("https://bridges.example.org/a")).isFalse()
    }

    @Test
    fun `external bridge servers are ignored`() = runTest {
        first.answer(200, """{"fi.mau.external_bridge_servers": ["https://elsewhere.example.org"]}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.NonePublished)
    }

    @Test
    fun `no places means could not ask`() = runTest {
        assertThat(discovery.discoverAt(emptyList())).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `wrong entry types are skipped`() = runTest {
        first.answer(200, """{"fi.mau.bridges": [42, null, {"url": "https://x.example.org"}, "https://bridges.example.org/a"]}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.Found(listOf("https://bridges.example.org/a")))
    }

    @Test
    fun `the second place is asked when the first has no list`() = runTest {
        first.answer(404)
        second.answer(200, """{"fi.mau.bridges": ["https://bridges.example.org/a"]}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown())))
            .isEqualTo(DiscoveryResult.Found(listOf("https://bridges.example.org/a")))
        assertThat(first.requestCount).isEqualTo(1)
        assertThat(second.requestCount).isEqualTo(1)
    }

    @Test
    fun `a list of only unusable URLs falls through to the next place`() = runTest {
        first.answer(200, """{"fi.mau.bridges": ["http://bridges.example.org/a"]}""")
        second.answer(200, """{"fi.mau.bridges": ["https://bridges.example.org/b"]}""")
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown())))
            .isEqualTo(DiscoveryResult.Found(listOf("https://bridges.example.org/b")))
    }

    @Test
    fun `offline everywhere means could not ask`() = runTest {
        val firstUrl = first.wellKnown()
        val secondUrl = second.wellKnown()
        first.shutdown()
        second.shutdown()
        assertThat(discovery.discoverAt(listOf(firstUrl, secondUrl))).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `server errors count as could not ask`() = runTest {
        first.answer(502)
        second.answer(500)
        assertThat(discovery.discoverAt(listOf(first.wellKnown(), second.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `one place offline and one with no file means could not ask`() = runTest {
        // The offline place may be the one that lists the bridges: do not forget them.
        val firstUrl = first.wellKnown()
        first.shutdown()
        second.answer(404)
        assertThat(discovery.discoverAt(listOf(firstUrl, second.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `a slow place times out`() = runTest {
        first.enqueue(MockResponse().setResponseCode(200).setBody("{}").setHeadersDelay(5, java.util.concurrent.TimeUnit.SECONDS))
        assertThat(discovery.discoverAt(listOf(first.wellKnown()))).isEqualTo(DiscoveryResult.CouldNotAsk)
    }

    @Test
    fun `places are the server name over https, then the homeserver URL`() {
        assertThat(wellKnownLocations("example.org", "https://matrix.example.org/some/path?x=1", allowCleartext = false).map { it.toString() }).containsExactly(
            "https://example.org/.well-known/matrix/mautrix",
            "https://matrix.example.org/.well-known/matrix/mautrix",
        ).inOrder()
    }

    @Test
    fun `a homeserver URL alone is asked alone, over http only when cleartext is allowed`() {
        assertThat(wellKnownLocations(null, "http://localhost:8008", allowCleartext = true).map { it.toString() })
            .containsExactly("http://localhost:8008/.well-known/matrix/mautrix")
        assertThat(wellKnownLocations(null, "http://localhost:8008", allowCleartext = false)).isEmpty()
        assertThat(wellKnownLocations("example.org", "http://matrix.example.org", allowCleartext = false).map { it.toString() })
            .containsExactly("https://example.org/.well-known/matrix/mautrix")
    }

    @Test
    fun `a server name that is not just a host and port is not asked`() {
        for (name in listOf("evil.example.org\\example.org", "evil.example.org/x", "user@example.org", "example.org?x", "example.org#x", "a b")) {
            assertThat(wellKnownLocations(name, null, allowCleartext = false)).isEmpty()
        }
    }

    @Test
    fun `user info in the homeserver URL is not sent`() {
        assertThat(wellKnownLocations(null, "https://user:secret@matrix.example.org", allowCleartext = false).map { it.toString() })
            .containsExactly("https://matrix.example.org/.well-known/matrix/mautrix")
    }

    @Test
    fun `the same place is asked once`() {
        assertThat(wellKnownLocations("example.org", "https://example.org/", allowCleartext = false).map { it.toString() })
            .containsExactly("https://example.org/.well-known/matrix/mautrix")
    }

    @Test
    fun `a server name with a port is kept`() {
        assertThat(wellKnownLocations("example.org:8448", null, allowCleartext = false).map { it.toString() })
            .containsExactly("https://example.org:8448/.well-known/matrix/mautrix")
    }

    @Test
    fun `unusable URLs are dropped`() {
        val urls = sanitizeBridgeUrls(
            listOf(
                "https://bridges.example.org/a/",
                "https://bridges.example.org/a",
                "http://bridges.example.org/cleartext",
                "https://user:secret@bridges.example.org/userinfo",
                "https://bridges.example.org/fragment#x",
                "https://bridges.example.org/query?x=1",
                "ftp://bridges.example.org/ftp",
                "not a url",
                "https://bridges.example.org/../admin",
                "https://bridges.example.org/a/%2e%2e/admin",
                "https://bridges.example.org/a/./b",
                "https://bridges.example.org/a\\..\\admin",
                " https://bridges.example.org/b ",
            ),
            allowCleartext = false,
        )
        assertThat(urls).containsExactly("https://bridges.example.org/a", "https://bridges.example.org/b").inOrder()
    }

    @Test
    fun `cleartext is allowed only by the policy flag`() {
        assertThat(sanitizeBridgeUrls(listOf("http://localhost:29320"), allowCleartext = true)).containsExactly("http://localhost:29320")
        assertThat(sanitizeBridgeUrls(listOf("http://localhost:29320"), allowCleartext = false)).isEmpty()
    }

    @Test
    fun `at most 20 are kept`() {
        val urls = sanitizeBridgeUrls((1..30).map { "https://bridges.example.org/$it" }, allowCleartext = false)
        assertThat(urls).hasSize(MAX_BRIDGES)
        assertThat(urls.first()).isEqualTo("https://bridges.example.org/1")
    }
}
