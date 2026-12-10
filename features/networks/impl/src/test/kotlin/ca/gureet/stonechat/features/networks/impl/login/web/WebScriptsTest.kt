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
        assertThat(WebScripts.ran("\"stonechat-ran\"")).isTrue()
        assertThat(WebScripts.ran("\"stonechat-ran\"")).isTrue()
        assertThat(WebScripts.ran("null")).isFalse()
        assertThat(WebScripts.ran(null)).isFalse()
    }

    @Test
    fun `extract_js runs in a function of its own, never through eval (Neon 11)`() {
        val asBody = WebScripts.extract("return fetch(\"/x\")", asBody = true)
        assertThat(asBody).contains("""})(new Function("return fetch(\"/x\")"));""")
        assertThat(asBody).doesNotContain("eval(")
        val asExpression = WebScripts.extract("getValues()", asBody = false)
        assertThat(asExpression).contains("})(function () {\nreturn (\ngetValues()\n);\n});")
        assertThat(asExpression).doesNotContain("eval(")
        // The snippet's function is an argument, made outside the wrapper: it cannot see post, done or fail.
        for (script in listOf(asBody, asExpression)) {
            assertThat(script).startsWith("(function (run) {")
            assertThat(script.indexOf("getValues()").coerceAtLeast(script.indexOf("return fetch"))).isGreaterThan(script.indexOf("return \"stonechat-ran\""))
            // A function result is called, and a promise awaited.
            assertThat(script).contains("if (typeof r === \"function\") r = r();")
            assertThat(script).contains("Promise.resolve(r).then(done, fail);")
        }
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
        val site = LoginSite.of("https://www.example.org/login", ::testRegistrable)
        val cookie = InitialCookie(name = "c", value = "v=1", domain = ".example.org", path = "/", secure = true, httpOnly = true)
        assertThat(WebScripts.initialCookie(cookie, site, isDebug = false))
            .isEqualTo("https://example.org/" to "c=v=1; Domain=example.org; Path=/; Secure; HttpOnly")
        assertThat(WebScripts.initialCookie(cookie.copy(value = "v; Domain=evil.example"), site, isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(name = "a=b"), site, isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "192.0.2.1"), site, isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(path = "x"), site, isDebug = false)).isNull()
        val rig = LoginSite.of("http://localhost:29330/pages/cookies.html", ::testRegistrable)
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "localhost", secure = false, httpOnly = false), rig, isDebug = true))
            .isEqualTo("http://localhost/" to "c=v=1; Path=/")
    }

    @Test
    fun `initial cookies must belong to the login site and never to a public suffix (Neon 4)`() {
        val site = LoginSite.of("https://www.example.org/login", ::testRegistrable)
        val cookie = InitialCookie(name = "c", value = "v", domain = "www.example.org", path = "/", secure = true, httpOnly = false)
        assertThat(WebScripts.initialCookie(cookie, site, isDebug = false)?.first).isEqualTo("https://www.example.org/")
        // An unrelated site, a look-alike, a sibling and a child of the login host are refused.
        for (domain in listOf("example.net", "evil.example", "example.org.evil.example", "notexample.org", "api.example.org", "a.www.example.org")) {
            assertThat(WebScripts.initialCookie(cookie.copy(domain = domain), site, isDebug = false)).isNull()
        }
        // The public suffix itself.
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "org"), site, isDebug = false)).isNull()
        val ukSite = LoginSite("login.example.co.uk", "example.co.uk")
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "co.uk"), ukSite, isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(domain = ".example.co.uk"), ukSite, isDebug = false)?.first)
            .isEqualTo("https://example.co.uk/")
        // Without the suffix list only the login host itself.
        val noList = LoginSite("login.example.co.uk", null)
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "example.co.uk"), noList, isDebug = false)).isNull()
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "login.example.co.uk"), noList, isDebug = false)).isNotNull()
        // No site at all: nothing.
        assertThat(WebScripts.initialCookie(cookie, null, isDebug = false)).isNull()
        // The rig's host in debug builds only matches a rig login page.
        assertThat(WebScripts.initialCookie(cookie.copy(domain = "localhost"), site, isDebug = true)).isNull()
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
