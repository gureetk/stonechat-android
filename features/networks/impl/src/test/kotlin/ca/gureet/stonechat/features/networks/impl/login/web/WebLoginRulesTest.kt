/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** M15 audit: the decisions `WebLoginController` makes, without a web view. */
class WebLoginRulesTest {
    private fun rulesFor(step: LoginStep.Cookies, features: WebFeatures = WebFeatures.ALL, isDebug: Boolean = false) =
        WebLoginRules(step, collectorFor(step), features, isDebug)

    @Test
    fun `cookies are read from each source's domain and the login URL, never from the page shown (Neon 7)`() {
        val step = aCookieStep(
            aField("a", aSource(CookieSourceType.COOKIE, "a", cookieDomain = ".Example.org")),
            aField("b", aSource(CookieSourceType.COOKIE, "b")),
            aField("c", aSource(CookieSourceType.COOKIE, "c", cookieDomain = "example.org")),
            url = "https://login.example.org/start?x=1",
        )
        assertThat(rulesFor(step).cookieReadUrls)
            .containsExactly("https://example.org/", "https://login.example.org/", "https://login.example.org/start?x=1")
            .inOrder()
    }

    @Test
    fun `cookie domains the policy blocks are not read, and a step without cookie sources reads none`() {
        val step = aCookieStep(
            aField("a", aSource(CookieSourceType.COOKIE, "a", cookieDomain = "intranet")),
            aField("b", aSource(CookieSourceType.COOKIE, "b", cookieDomain = "192.0.2.1")),
        )
        assertThat(rulesFor(step).cookieReadUrls).containsExactly("https://login.example.org/")
        val storageOnly = aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a")))
        assertThat(rulesFor(storageOnly).cookieReadUrls).isEmpty()
    }

    @Test
    fun `the rig's host is read over http in debug builds only`() {
        val step = aCookieStep(
            aField("username", aSource(CookieSourceType.COOKIE, "username", cookieDomain = "localhost")),
            url = "http://localhost:29330/pages/cookies.html",
        )
        assertThat(rulesFor(step, isDebug = true).cookieReadUrls)
            .containsExactly("http://localhost/", "http://localhost:29330/pages/cookies.html")
        assertThat(rulesFor(step, isDebug = false).cookieReadUrls).isEmpty()
    }

    @Test
    fun `messages are taken only from a main frame of the login origin (Neon 9)`() {
        val rules = rulesFor(aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a")), url = "https://login.example.org/x"))
        assertThat(rules.loginOrigin).isEqualTo("https://login.example.org")
        assertThat(rules.acceptsMessage("https://login.example.org", isMainFrame = true)).isTrue()
        // A frame inside the page, even of the same origin.
        assertThat(rules.acceptsMessage("https://login.example.org", isMainFrame = false)).isFalse()
        // Another origin: a redirect to www., another port, http, another site, an opaque origin.
        assertThat(rules.acceptsMessage("https://www.example.org", isMainFrame = true)).isFalse()
        assertThat(rules.acceptsMessage("https://login.example.org:8443", isMainFrame = true)).isFalse()
        assertThat(rules.acceptsMessage("http://login.example.org", isMainFrame = true)).isFalse()
        assertThat(rules.acceptsMessage("https://evil.example", isMainFrame = true)).isFalse()
        assertThat(rules.acceptsMessage("null", isMainFrame = true)).isFalse()
        assertThat(rules.acceptsMessage(null, isMainFrame = true)).isFalse()
    }

    @Test
    fun `local-storage keys come from readable sources only`() {
        val step = aCookieStep(
            aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "token"), aSource(CookieSourceType.COOKIE, "a")),
            aField("b", aSource(CookieSourceType.LOCAL_STORAGE, "other")),
        )
        assertThat(rulesFor(step).localStorageKeys).containsExactly("token", "other")
        assertThat(rulesFor(step, features = WebFeatures.NONE).localStorageKeys).isEmpty()
    }

    @Test
    fun `headers are read only from requests to the login site, and only when a header source exists (Neon 5)`() {
        val withHeader = aCookieStep(aField("t", aSource(CookieSourceType.REQUEST_HEADER, "Authorization")))
        val rules = rulesFor(withHeader)
        assertThat(rules.readsHeadersOf("https://login.example.org/api")).isTrue()
        assertThat(rules.readsHeadersOf("https://api.example.org/graphql")).isTrue()
        assertThat(rules.readsHeadersOf("https://cdn.example.net/lib.js")).isFalse()
        assertThat(rules.readsHeadersOf("https://example.org.evil.example/")).isFalse()
        assertThat(rules.readsHeadersOf("not a url")).isFalse()
        val withoutHeader = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a")))
        assertThat(rulesFor(withoutHeader).readsHeadersOf("https://login.example.org/api")).isFalse()
    }

    @Test
    fun `headers and redirect addresses are taken only while the main frame is on the login site (S6)`() {
        val step = aCookieStep(
            aField("t", aSource(CookieSourceType.REQUEST_HEADER, "Authorization")),
            aField("r", aSource(CookieSourceType.REDIRECT_URL)),
        )
        val rules = rulesFor(step)
        // From the start the page is the login URL.
        assertThat(rules.mainFrameOnLoginSite).isTrue()
        assertThat(rules.readsHeadersOf("https://login.example.org/api")).isTrue()
        assertThat(rules.readsRedirects).isTrue()

        // The person followed a link to another site: its requests to the login site, and its navigations, supply nothing.
        rules.onMainFrameAt("https://accounts.example.net/signin")
        assertThat(rules.mainFrameOnLoginSite).isFalse()
        assertThat(rules.readsHeadersOf("https://login.example.org/api")).isFalse()
        assertThat(rules.readsRedirects).isFalse()

        // Back on the login site, or a page of its own site, values are taken again.
        rules.onMainFrameAt("https://www.example.org/welcome")
        assertThat(rules.readsHeadersOf("https://login.example.org/api")).isTrue()
        assertThat(rules.readsRedirects).isTrue()

        // A look-alike host, an address the policy blocks, and one that is not an address are other sites.
        for (other in listOf("https://login.example.org.evil.example/", "http://login.example.org/", "intent://scan#Intent;end", "not a url")) {
            rules.onMainFrameAt("https://login.example.org/")
            rules.onMainFrameAt(other)
            assertThat(rules.readsHeadersOf("https://login.example.org/api")).isFalse()
            assertThat(rules.readsRedirects).isFalse()
        }
    }

    @Test
    fun `bridge scripts run only on the login page's own origin (S3)`() {
        val rules = rulesFor(aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a")), url = "https://login.example.org/x"))
        assertThat(rules.runsScriptsOn("https://login.example.org/")).isTrue()
        assertThat(rules.runsScriptsOn("https://login.example.org/other?next=1#top")).isTrue()
        // A page the login page led to ("Continue with Google"), another subdomain of the site, another port or scheme, a
        // look-alike, and what is not a page.
        for (other in listOf(
            "https://accounts.example.net/signin",
            "https://www.example.org/",
            "https://example.org/",
            "https://login.example.org:8443/",
            "http://login.example.org/",
            "https://login.example.org.evil.example/",
            "about:blank",
            "intent://scan#Intent;end",
            "not a url",
            "",
        )) {
            assertThat(rules.runsScriptsOn(other)).isFalse()
        }
        assertThat(rules.runsScriptsOn(null)).isFalse()
    }

    @Test
    fun `the rig's page runs the scripts in debug builds only (S3)`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a")), url = "http://localhost:29330/pages/localstorage.html")
        assertThat(rulesFor(step, isDebug = true).runsScriptsOn("http://localhost:29330/pages/localstorage.html")).isTrue()
        assertThat(rulesFor(step, isDebug = true).runsScriptsOn("http://localhost:29331/")).isFalse()
        assertThat(rulesFor(step, isDebug = false).runsScriptsOn("http://localhost:29330/pages/localstorage.html")).isFalse()
    }
}

/** M15 audit (Neon 13): the blocked notice and what happens when a page starts. */
class WebNavigationTest {
    @Test
    fun `a blocked navigation is refused and shows the notice, and the next allowed page clears it`() {
        val navigation = WebNavigation(isDebug = false)
        assertThat(navigation.onNavigationRequest("https://www.example.org/next")).isFalse()
        assertThat(navigation.blockedNotice).isFalse()
        assertThat(navigation.onNavigationRequest("http://www.example.org/plain")).isTrue()
        assertThat(navigation.onNavigationRequest("intent://scan#Intent;end")).isTrue()
        assertThat(navigation.blockedNotice).isTrue()
        assertThat(navigation.onPageStarted("https://www.example.org/other")).isEqualTo(WebNavigation.PageStart.Show("www.example.org"))
        assertThat(navigation.blockedNotice).isFalse()
    }

    @Test
    fun `a page that starts at a blocked address is stopped, and the page gone back to keeps the notice`() {
        val navigation = WebNavigation(isDebug = false)
        navigation.onPageStarted("https://login.example.org/")
        // A server redirect to a local name, seen only when the page starts.
        assertThat(navigation.onPageStarted("https://router.local/")).isEqualTo(WebNavigation.PageStart.StopAndGoBack)
        assertThat(navigation.blockedNotice).isTrue()
        // The page the view went back to: the notice stays, so the person sees why.
        assertThat(navigation.onPageStarted("https://login.example.org/")).isEqualTo(WebNavigation.PageStart.Show("login.example.org"))
        assertThat(navigation.blockedNotice).isTrue()
        // The next page clears it.
        navigation.onPageStarted("https://login.example.org/2fa")
        assertThat(navigation.blockedNotice).isFalse()
    }

    @Test
    fun `a blocked request shows the notice until the next allowed page`() {
        val navigation = WebNavigation(isDebug = false)
        navigation.onBlockedRequest()
        assertThat(navigation.blockedNotice).isTrue()
        navigation.onPageStarted("https://login.example.org/")
        assertThat(navigation.blockedNotice).isFalse()
    }

    @Test
    fun `the host shown is the policy's, and the rig is allowed in debug builds only`() {
        assertThat(WebNavigation(isDebug = true).onPageStarted("http://localhost:29330/pages/cookies.html"))
            .isEqualTo(WebNavigation.PageStart.Show("localhost"))
        assertThat(WebNavigation(isDebug = false).onPageStarted("http://localhost:29330/pages/cookies.html"))
            .isEqualTo(WebNavigation.PageStart.StopAndGoBack)
        assertThat(WebNavigation(isDebug = false).hostOf("https://good.example@evil.example/")).isEqualTo("evil.example")
    }
}

class LoginSiteTest {
    @Test
    fun `the site is the login host's registrable domain, or the host alone without one`() {
        val site = LoginSite.of("https://Login.Example.co.uk/x") { "example.co.uk" }!!
        assertThat(site.host).isEqualTo("login.example.co.uk")
        assertThat(site.contains("api.example.co.uk")).isTrue()
        assertThat(site.contains("example.co.uk")).isTrue()
        assertThat(site.contains("other.co.uk")).isFalse()
        assertThat(site.contains("example.co.uk.evil.example")).isFalse()
        assertThat(site.contains("")).isFalse()
        assertThat(site.allowsCookieDomain(".example.co.uk")).isTrue()
        assertThat(site.allowsCookieDomain("co.uk")).isFalse()
        assertThat(site.allowsCookieDomain("api.example.co.uk")).isFalse()

        val noList = LoginSite.of("https://login.example.org/") { null }!!
        assertThat(noList.registrableDomain).isNull()
        assertThat(noList.contains("login.example.org")).isTrue()
        assertThat(noList.contains("a.login.example.org")).isTrue()
        assertThat(noList.contains("example.org")).isFalse()
        assertThat(noList.allowsCookieDomain("example.org")).isFalse()
    }

    @Test
    fun `a suffix answer that does not contain the host is ignored, and a URL without a host has no site`() {
        assertThat(LoginSite.of("https://login.example.org/") { "evil.example" }!!.registrableDomain).isNull()
        assertThat(LoginSite.of("not a url")).isNull()
        assertThat(LoginSite.of("example-app://auth")).isNull()
    }
}
