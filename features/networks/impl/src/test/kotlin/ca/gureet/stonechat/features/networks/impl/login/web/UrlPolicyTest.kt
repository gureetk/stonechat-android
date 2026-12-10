/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.login.web.UrlPolicy.BlockReason
import ca.gureet.stonechat.features.networks.impl.login.web.UrlPolicy.Decision
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UrlPolicyTest {
    private fun release(url: String) = UrlPolicy.check(url, isDebug = false)
    private fun debug(url: String) = UrlPolicy.check(url, isDebug = true)

    @Test
    fun `https to a host name is allowed in every build`() {
        assertThat(release("https://www.example.org/login?next=/")).isEqualTo(Decision.Allowed("www.example.org"))
        assertThat(debug("https://www.example.org:8443/")).isEqualTo(Decision.Allowed("www.example.org"))
    }

    @Test
    fun `http is refused in release and allowed only to the rig's hosts in debug`() {
        assertThat(release("http://www.example.org/")).isEqualTo(Decision.Blocked(BlockReason.NOT_SECURE))
        assertThat(debug("http://www.example.org/")).isEqualTo(Decision.Blocked(BlockReason.NOT_SECURE))
        for (host in listOf("localhost", "127.0.0.1", "10.0.2.2")) {
            assertThat(debug("http://$host:29330/pages/cookies.html")).isEqualTo(Decision.Allowed(host))
            assertThat(release("http://$host:29330/pages/cookies.html")).isInstanceOf(Decision.Blocked::class.java)
        }
        assertThat(release("http://localhost/")).isEqualTo(Decision.Blocked(BlockReason.NOT_SECURE))
    }

    @Test
    fun `IP literals are refused in release, in every form`() {
        for (url in listOf(
            "https://127.0.0.1/",
            "https://93.184.216.34/",
            "https://[::1]/",
            "https://[2001:db8::1]:443/",
            // Decimal, hex, octal and short forms that Chromium reads as IPv4.
            "https://2130706433/",
            "https://0x7f000001/",
            "https://0177.0.0.1/",
            "https://127.1/",
            "https://example.0x10/",
        )) {
            assertThat(release(url)).isEqualTo(Decision.Blocked(BlockReason.IP_ADDRESS))
        }
        // Debug allows only the rig's own addresses.
        assertThat(debug("https://93.184.216.34/")).isEqualTo(Decision.Blocked(BlockReason.IP_ADDRESS))
        assertThat(debug("http://2130706433/")).isEqualTo(Decision.Blocked(BlockReason.IP_ADDRESS))
        assertThat(debug("https://127.0.0.1/")).isEqualTo(Decision.Allowed("127.0.0.1"))
    }

    @Test
    fun `other schemes and a missing scheme are refused`() {
        for (url in listOf(
            "file:///sdcard/x.html",
            "content://ca.gureet.stonechat.debug.fileprovider/x",
            "intent://scan/#Intent;scheme=zxing;end",
            "market://details?id=x",
            "javascript:alert(1)",
            "JavaScript:alert(1)",
            "data:text/html,<p>x</p>",
            "about:blank",
            "blob:https://example.org/uuid",
            "fb-messenger://auth?code=x",
            "www.example.org/login",
            "//www.example.org/login",
            " https://www.example.org/",
            "java\tscript:alert(1)",
            "",
        )) {
            assertThat(release(url)).isEqualTo(Decision.Blocked(BlockReason.NOT_A_WEB_ADDRESS))
            assertThat(debug(url)).isEqualTo(Decision.Blocked(BlockReason.NOT_A_WEB_ADDRESS))
        }
    }

    @Test
    fun `user info is not the host`() {
        assertThat(release("https://good.example@evil.example/")).isEqualTo(Decision.Allowed("evil.example"))
        assertThat(release("https://good.example:pw@evil.example/")).isEqualTo(Decision.Allowed("evil.example"))
        assertThat(debug("http://localhost@evil.example/")).isEqualTo(Decision.Blocked(BlockReason.NOT_SECURE))
        // A backslash ends the host, as in Chromium.
        assertThat(UrlPolicy.displayHost("https://evil.example\\@good.example/")).isEqualTo("evil.example")
    }

    @Test
    fun `a very long address is refused`() {
        val base = "https://www.example.org/?q="
        assertThat(release(base + "a".repeat(UrlPolicy.MAX_URL_LENGTH - base.length))).isInstanceOf(Decision.Allowed::class.java)
        assertThat(release(base + "a".repeat(UrlPolicy.MAX_URL_LENGTH - base.length + 1))).isEqualTo(Decision.Blocked(BlockReason.TOO_LONG))
    }

    @Test
    fun `upper case schemes and hosts are handled`() {
        assertThat(release("HTTPS://WWW.EXAMPLE.ORG/Login")).isEqualTo(Decision.Allowed("www.example.org"))
        assertThat(release("HTTP://WWW.EXAMPLE.ORG/")).isEqualTo(Decision.Blocked(BlockReason.NOT_SECURE))
    }

    @Test
    fun `an international host is shown in its punycode form`() {
        val decision = release("https://exämple.org/") as Decision.Allowed
        assertThat(decision.host).isEqualTo("xn--exmple-cua.org")
        // A Cyrillic look-alike of "apple.com" is shown as what it is.
        assertThat((release("https://аррӏе.com/") as Decision.Allowed).host).startsWith("xn--")
    }

    @Test
    fun `IP detection follows the ends-in-a-number rule`() {
        assertThat(UrlPolicy.isIpAddress("1.2.3.4")).isTrue()
        assertThat(UrlPolicy.isIpAddress("example.123")).isTrue()
        assertThat(UrlPolicy.isIpAddress("0x")).isTrue()
        assertThat(UrlPolicy.isIpAddress("example.org")).isFalse()
        assertThat(UrlPolicy.isIpAddress("123.example.org")).isFalse()
        assertThat(UrlPolicy.isIpAddress("0xg")).isFalse()
    }

    @Test
    fun `M15 audit local names are refused in release and debug, except the rig's hosts in debug`() {
        for (url in listOf(
            "https://localhost/",
            "https://localhost:8443/login",
            "https://app.localhost/",
            "https://intranet/",
            "https://router.local/",
            "https://login.corp.internal/",
            "https://nas.lan/",
            "https://printer.home.arpa/",
            "https://router.home/",
            "https://sso.corp/",
            "https://box.localdomain/",
            "https://site.test/",
            "https://LOCALHOST./",
        )) {
            assertThat(release(url)).isEqualTo(Decision.Blocked(BlockReason.LOCAL_NAME))
        }
        assertThat(debug("https://router.local/")).isEqualTo(Decision.Blocked(BlockReason.LOCAL_NAME))
        assertThat(debug("https://intranet/")).isEqualTo(Decision.Blocked(BlockReason.LOCAL_NAME))
        // The rig's own hosts, in debug builds only.
        assertThat(debug("https://localhost/")).isEqualTo(Decision.Allowed("localhost"))
        assertThat(debug("http://localhost:29330/pages/cookies.html")).isEqualTo(Decision.Allowed("localhost"))
        // Ordinary sites, including ones whose names merely contain a local word.
        for (host in listOf("www.example.org", "local.example.org", "internal-login.example.com", "example.co.uk", "localhost.example.org")) {
            assertThat(release("https://$host/")).isEqualTo(Decision.Allowed(host))
        }
    }
}
