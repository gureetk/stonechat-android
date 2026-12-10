/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.InitialCookie
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WebScriptsTest {
    @Test
    fun `a local storage message is read with its string values only`() {
        val message = WebScripts.parseMessage("""{"kind":"local_storage","values":{"token":"abc","n":1,"o":{}}}""")
        assertThat(message).isEqualTo(WebScripts.Message(WebScripts.Kind.LOCAL_STORAGE, mapOf("token" to "abc")))
    }

    @Test
    fun `extract messages are read and anything else is dropped`() {
        assertThat(WebScripts.parseMessage("""{"kind":"extract","values":{"a":"b"}}""")?.kind).isEqualTo(WebScripts.Kind.EXTRACT)
        assertThat(WebScripts.parseMessage("""{"kind":"extract_failed","values":{}}""")?.kind).isEqualTo(WebScripts.Kind.EXTRACT_FAILED)
        assertThat(WebScripts.parseMessage(null)).isNull()
        assertThat(WebScripts.parseMessage("not json")).isNull()
        assertThat(WebScripts.parseMessage("""["extract"]""")).isNull()
        assertThat(WebScripts.parseMessage("""{"kind":"other","values":{}}""")).isNull()
        assertThat(WebScripts.parseMessage("""{"kind":"extract"}""")).isNull()
        val big = "x".repeat(WebScripts.MAX_MESSAGE_LENGTH)
        assertThat(WebScripts.parseMessage("""{"kind":"extract","values":{"a":"$big"}}""")).isNull()
    }

    @Test
    fun `a message never shows its values in its text`() {
        val message = WebScripts.Message(WebScripts.Kind.EXTRACT, mapOf("token" to "not-a-real-secret"))
        assertThat(message.toString()).doesNotContain("not-a-real-secret")
    }

    @Test
    fun `scripts quote what they are given and report that they ran`() {
        val storage = WebScripts.localStorage(listOf("a\"b"))
        assertThat(storage).contains("""["a\"b"]""")
        assertThat(storage).contains(WebScripts.LISTENER_NAME)
        assertThat(WebScripts.extract("fetch(\"/x\")", asEval = true)).contains("""eval("fetch(\"/x\")")""")
        assertThat(WebScripts.extract("getValues()", asEval = false)).contains("Promise.resolve((\ngetValues()\n))")
        assertThat(WebScripts.ran("\"stonechat-ran\"")).isTrue()
        assertThat(WebScripts.ran("null")).isFalse()
        assertThat(WebScripts.ran(null)).isFalse()
    }

    @Test
    fun `the origin is scheme and host, with the port only when it is not the default`() {
        assertThat(WebScripts.originOf("https://www.example.org/login?x=1")).isEqualTo("https://www.example.org")
        assertThat(WebScripts.originOf("https://www.example.org:8443/")).isEqualTo("https://www.example.org:8443")
        assertThat(WebScripts.originOf("http://localhost:29330/pages/cookies.html")).isEqualTo("http://localhost:29330")
        assertThat(WebScripts.originOf("https://[::1]/")).isNull()
        assertThat(WebScripts.originOf("intent://x")).isNull()
    }

    @Test
    fun `initial cookies are set on their own domain and unsafe ones are refused`() {
        val cookie = InitialCookie(name = "c", value = "v=1", domain = ".example.org", path = "/", secure = true, httpOnly = true)
        assertThat(WebScripts.initialCookie(cookie, isDebug = false))
            .isEqualTo("https://example.org/" to "c=v=1; Domain=example.org; Path=/; Secure; HttpOnly")
        assertThat(WebScripts.initialCookie(cookie.copy(value = "v; Domain=evil.example"), isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(name = "a=b"), isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "192.0.2.1"), isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(path = "x"), isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "localhost", secure = false, httpOnly = false), isDebug = true))
            .isEqualTo("http://localhost/" to "c=v=1; Path=/")
    }

    @Test
    fun `the user agent follows the hints`() {
        val own = "Mozilla/5.0 (Linux; Android 13; Pixel) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.6099.0 Mobile Safari/537.36"
        assertThat(UserAgents.choose(listOf("native", "desktop"), "Bridge/1", own)).isEqualTo(UserAgents.Choice.NATIVE to own)
        assertThat(UserAgents.choose(emptyList(), "Bridge/1", own)).isEqualTo(UserAgents.Choice.BRIDGE to "Bridge/1")
        assertThat(UserAgents.choose(listOf("desktop"), "Bad\nAgent", own).first).isEqualTo(UserAgents.Choice.DESKTOP)
        assertThat(UserAgents.choose(listOf("desktop"), null, own).second).contains("Chrome/120.0.6099.0 Safari")
        assertThat(UserAgents.choose(listOf("desktop"), null, "NoChromeHere")).isEqualTo(UserAgents.Choice.NATIVE to "NoChromeHere")
        assertThat(UserAgents.choose(emptyList(), null, own)).isEqualTo(UserAgents.Choice.NATIVE to own)
    }
}
