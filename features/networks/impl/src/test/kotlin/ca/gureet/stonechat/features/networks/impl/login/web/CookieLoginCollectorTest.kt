/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.CookieField
import ca.gureet.stonechat.features.networks.impl.client.CookieSource
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import com.google.common.truth.Truth.assertThat
import org.junit.Test

internal fun aSource(
    type: CookieSourceType,
    name: String = "",
    requestUrlRegex: String? = null,
    cookieDomain: String? = null,
) = CookieSource(type = type, rawType = type.name.lowercase(), name = name, requestUrlRegex = requestUrlRegex, cookieDomain = cookieDomain)

internal fun aField(id: String, vararg sources: CookieSource, required: Boolean = true, pattern: String? = null) =
    CookieField(id = id, required = required, sources = sources.toList(), pattern = pattern)

internal fun aCookieStep(
    vararg fields: CookieField,
    url: String = "https://login.example.org/",
    waitForUrlPattern: String? = null,
    extractJs: String? = null,
    initJs: String? = null,
    jsRequired: Boolean = false,
    hidden: Boolean = false,
    loginId: String = "process-1",
) = LoginStep.Cookies(
    loginId = loginId,
    stepId = "cookies",
    txnId = "txn",
    instructions = null,
    url = url,
    userAgent = null,
    userAgentHints = emptyList(),
    waitForUrlPattern = waitForUrlPattern,
    extractJs = extractJs,
    initJs = initJs,
    hidden = hidden,
    fields = fields.toList(),
    jsRequired = jsRequired,
)

/**
 * A stand-in for the Public Suffix List, which is not available in JVM unit tests: the last two labels are the
 * registrable domain (`example.org` for `login.example.org`). Good enough for the `.org`, `.net` and `.example` hosts
 * the tests use.
 */
internal fun testRegistrable(host: String): String? = host.split('.').takeIf { it.size >= 2 }?.takeLast(2)?.joinToString(".")

internal fun testSite(step: LoginStep.Cookies) = LoginSite.of(step.url, ::testRegistrable)

internal fun collectorFor(step: LoginStep.Cookies, isCollectable: (CookieSource) -> Boolean = { true }) =
    CookieLoginCollector(step, testSite(step), isCollectable)

class CookieLoginCollectorTest {
    private val metaStep = aCookieStep(
        aField("c_user", aSource(CookieSourceType.COOKIE, "c_user", cookieDomain = "example.org"), pattern = "^[0-9]+$"),
        aField(
            "xs",
            aSource(CookieSourceType.COOKIE, "xs", cookieDomain = ".example.org"),
            aSource(CookieSourceType.REQUEST_HEADER, "X-Xs", requestUrlRegex = "^https://api\\.example\\.org/"),
        ),
        aField("token", aSource(CookieSourceType.REQUEST_HEADER, "Authorization", requestUrlRegex = "/graphql"), required = false),
        aField("code", aSource(CookieSourceType.REDIRECT_URL, requestUrlRegex = "^example-app://auth"), required = false),
        waitForUrlPattern = "^https://www\\.example\\.org/home",
    )

    @Test
    fun `cookies from the page fill the fields that name them`() {
        val collector = collectorFor(metaStep)
        assertThat(collector.state.missingRequired).containsExactly("c_user", "xs")
        assertThat(collector.state.canFinishByHand).isFalse()
        assertThat(collector.onCookies("https://www.example.org/login", "datr=a; c_user=12345; xs=99%3Aabc; sb=b")).isTrue()
        assertThat(collector.state.values.asMap()).containsExactly("c_user", "12345", "xs", "99%3Aabc")
        // Kept as received, not decoded.
        assertThat(collector.state.values.asMap()["xs"]).isEqualTo("99%3Aabc")
        assertThat(collector.state.sources["c_user"]).isEqualTo(CollectedFrom.COOKIE)
        assertThat(collector.state.missingRequired).isEmpty()
        assertThat(collector.state.canFinishByHand).isTrue()
        // The wait pattern has not matched yet.
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        assertThat(collector.onPageUrl("https://www.example.org/home?ref=login")).isTrue()
        assertThat(collector.state.readyForAutoSubmit).isTrue()
    }

    @Test
    fun `a value whose pattern check was late counts at the next read, once (S7)`() {
        val collector = collectorFor(metaStep)
        assertThat(collector.onPageUrl("https://www.example.org/home")).isTrue()
        withBlockedRegexExecutor {
            // The value is kept, but the check could not run in time: not enough for an automatic submit yet.
            assertThat(collector.onCookies("https://example.org/", "c_user=12345; xs=99")).isTrue()
            assertThat(collector.state.values.asMap()).containsExactly("c_user", "12345", "xs", "99")
            assertThat(collector.state.canFinishByHand).isTrue()
            assertThat(collector.state.readyForAutoSubmit).isFalse()
        }
        // The next read of the same value is checked again, and the pass counts.
        val before = collector.version
        assertThat(collector.onCookies("https://example.org/", "c_user=12345; xs=99")).isTrue()
        assertThat(collector.version).isGreaterThan(before)
        assertThat(collector.state.readyForAutoSubmit).isTrue()
        // And then nothing changes any more.
        assertThat(collector.onCookies("https://example.org/", "c_user=12345; xs=99")).isFalse()
    }

    @Test
    fun `a value that fails its pattern is not turned into a pass by being read again (S7)`() {
        val collector = collectorFor(metaStep)
        collector.onCookies("https://example.org/", "c_user=abc; xs=99")
        collector.onPageUrl("https://www.example.org/home")
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        assertThat(collector.onCookies("https://example.org/", "c_user=abc; xs=99")).isFalse()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        assertThat(collector.state.canFinishByHand).isTrue()
    }

    @Test
    fun `a cookie domain matches subdomains and ignores a leading dot, but not other domains`() {
        val collector = collectorFor(metaStep)
        collector.onCookies("https://notexample.org/", "c_user=1; xs=2")
        assertThat(collector.state.values.isEmpty()).isTrue()
        collector.onCookies("https://example.org.evil.example/", "c_user=1; xs=2")
        assertThat(collector.state.values.isEmpty()).isTrue()
        collector.onCookies("https://m.EXAMPLE.org/", "c_user=1; xs=2")
        assertThat(collector.state.values.asMap()).containsExactly("c_user", "1", "xs", "2")
        assertThat(CookieLoginCollector.hostMatchesDomain("example.org", ".example.org")).isTrue()
        assertThat(CookieLoginCollector.hostMatchesDomain("a.b.example.org", "example.org")).isTrue()
        assertThat(CookieLoginCollector.hostMatchesDomain("example.org", "")).isFalse()
    }

    @Test
    fun `a source with no cookie domain reads the login host only (Neon 7)`() {
        val step = aCookieStep(aField("session", aSource(CookieSourceType.COOKIE, "session")))
        val collector = collectorFor(step)
        assertThat(collector.cookieDomainOf(step.fields.single().sources.single())).isEqualTo("login.example.org")
        // Another site, a sibling subdomain and the parent domain are not the login host.
        collector.onCookies("https://anything.example.net/", "session=s")
        collector.onCookies("https://other.example.org/", "session=s")
        collector.onCookies("https://example.org/", "session=s")
        assertThat(collector.state.values.isEmpty()).isTrue()
        collector.onCookies("https://login.example.org/", "session=s")
        assertThat(collector.state.values.asMap()).containsExactly("session", "s")
    }

    @Test
    fun `a login URL with no host reads no cookie without a domain`() {
        val step = aCookieStep(aField("session", aSource(CookieSourceType.COOKIE, "session")), url = "not a url")
        val collector = CookieLoginCollector(step)
        assertThat(collector.site).isNull()
        collector.onCookies("https://login.example.org/", "session=s")
        assertThat(collector.state.values.isEmpty()).isTrue()
    }

    @Test
    fun `any one source is enough, and a later non-empty value replaces an earlier one`() {
        val collector = collectorFor(metaStep)
        collector.onRequestHeader("https://api.example.org/v1", "x-xs", "from-header")
        assertThat(collector.state.values.asMap()["xs"]).isEqualTo("from-header")
        assertThat(collector.state.sources["xs"]).isEqualTo(CollectedFrom.REQUEST_HEADER)
        collector.onCookies("https://www.example.org/", "xs=from-cookie")
        assertThat(collector.state.values.asMap()["xs"]).isEqualTo("from-cookie")
        // Empty values do not count and do not replace.
        collector.onCookies("https://www.example.org/", "xs=")
        assertThat(collector.state.values.asMap()["xs"]).isEqualTo("from-cookie")
        assertThat(collector.onCookies("https://www.example.org/", "xs=from-cookie")).isFalse()
    }

    @Test
    fun `header sources apply only to requests their regex matches, names without case`() {
        val collector = collectorFor(metaStep)
        assertThat(collector.wantsHeaderFrom("https://www.example.org/graphql")).isTrue()
        assertThat(collector.wantsHeaderFrom("https://cdn.example.org/a.js")).isFalse()
        collector.onRequestHeader("https://cdn.example.org/a.js", "Authorization", "nope")
        assertThat(collector.state.values.asMap()).doesNotContainKey("token")
        collector.onRequestHeader("https://www.example.org/api/graphql/", "AUTHORIZATION", "Bearer t")
        assertThat(collector.state.values.asMap()["token"]).isEqualTo("Bearer t")
        assertThat(collector.headerNames).containsExactly("x-xs", "authorization")
    }

    @Test
    fun `a header source without a regex applies to every request to the login site, and one with a broken regex to none`() {
        val step = aCookieStep(
            aField("any", aSource(CookieSourceType.REQUEST_HEADER, "X-Any")),
            aField("broken", aSource(CookieSourceType.REQUEST_HEADER, "X-Broken", requestUrlRegex = "(unclosed"), required = false),
        )
        val collector = collectorFor(step)
        collector.onRequestHeader("https://x.example.org/", "X-Any", "a")
        collector.onRequestHeader("https://x.example.org/", "X-Broken", "b")
        assertThat(collector.state.values.asMap()).containsExactly("any", "a")
    }

    @Test
    fun `headers sent to another site are never read, regex or not (Neon 5)`() {
        val step = aCookieStep(
            aField("any", aSource(CookieSourceType.REQUEST_HEADER, "Authorization")),
            aField("api", aSource(CookieSourceType.REQUEST_HEADER, "X-Api", requestUrlRegex = "/api/"), required = false),
        )
        val collector = collectorFor(step)
        assertThat(collector.wantsHeaderFrom("https://tracker.example.net/api/")).isFalse()
        collector.onRequestHeader("https://tracker.example.net/", "Authorization", "third-party")
        collector.onRequestHeader("https://tracker.example.net/api/", "X-Api", "third-party")
        collector.onRequestHeader("https://example.org.evil.example/api/", "X-Api", "third-party")
        assertThat(collector.state.values.isEmpty()).isTrue()
        // The login host's own registrable domain counts.
        assertThat(collector.isOnLoginSite("https://api.example.org/api/")).isTrue()
        collector.onRequestHeader("https://api.example.org/api/", "X-Api", "own")
        assertThat(collector.state.values.asMap()).containsExactly("api", "own")
    }

    @Test
    fun `without the suffix list, the site is the login host and its subdomains`() {
        val step = aCookieStep(aField("any", aSource(CookieSourceType.REQUEST_HEADER, "X-Any")))
        val collector = CookieLoginCollector(step, LoginSite.of(step.url) { null })
        assertThat(collector.isOnLoginSite("https://api.example.org/")).isFalse()
        assertThat(collector.isOnLoginSite("https://a.login.example.org/")).isTrue()
        assertThat(collector.isOnLoginSite("https://login.example.org/")).isTrue()
    }

    @Test
    fun `a redirect source with a regex takes the address of a matching navigation, even one the policy blocks`() {
        val collector = collectorFor(metaStep)
        collector.onRedirect("https://www.example.org/next", allowedByPolicy = true)
        assertThat(collector.state.values.asMap()).doesNotContainKey("code")
        collector.onRedirect("example-app://auth?code=abc", allowedByPolicy = false)
        assertThat(collector.state.values.asMap()["code"]).isEqualTo("example-app://auth?code=abc")
    }

    @Test
    fun `a redirect source without a regex takes only addresses the policy allows (Neon 8)`() {
        val step = aCookieStep(aField("url", aSource(CookieSourceType.REDIRECT_URL)))
        val collector = collectorFor(step)
        collector.onRedirect("http://attacker.example/steal", allowedByPolicy = false)
        collector.onRedirect("intent://x#Intent;end", allowedByPolicy = false)
        assertThat(collector.state.values.isEmpty()).isTrue()
        collector.onRedirect("https://www.example.org/done?code=1", allowedByPolicy = true)
        assertThat(collector.state.values.asMap()).containsExactly("url", "https://www.example.org/done?code=1")
    }

    @Test
    fun `local storage values fill their fields`() {
        val step = aCookieStep(
            aField("username", aSource(CookieSourceType.LOCAL_STORAGE, "username")),
            aField("password", aSource(CookieSourceType.LOCAL_STORAGE, "password")),
            url = "http://localhost:29330/pages/localstorage.html",
        )
        val collector = collectorFor(step)
        collector.onLocalStorage("http://localhost:29330", "username", "rig")
        assertThat(collector.state.canFinishByHand).isFalse()
        collector.onLocalStorage("http://localhost:29330", "password", "pw")
        collector.onLocalStorage("http://localhost:29330", "other", "x")
        assertThat(collector.state.values.asMap()).containsExactly("username", "rig", "password", "pw")
        // Another origin, even on the same host, is refused (Neon 9).
        collector.onLocalStorage("http://localhost:8080", "username", "other-origin")
        collector.onLocalStorage("", "username", "no-origin")
        assertThat(collector.state.values.asMap()["username"]).isEqualTo("rig")
        // No wait pattern: ready as soon as the fields are.
        assertThat(collector.state.readyForAutoSubmit).isTrue()
    }

    @Test
    fun `the extract script fills fields by ID and unknown IDs are ignored`() {
        val collector = collectorFor(metaStep)
        assertThat(collector.onExtractResult(mapOf("c_user" to "7", "unknown" to "x", "xs" to ""))).isTrue()
        assertThat(collector.state.values.asMap()).containsExactly("c_user", "7")
        assertThat(collector.state.sources["c_user"]).isEqualTo(CollectedFrom.EXTRACT_JS)
    }

    @Test
    fun `a value failing the field's pattern is a fallback for Done, never for an automatic submit`() {
        val step = aCookieStep(aField("c_user", aSource(CookieSourceType.COOKIE, "c_user"), pattern = "^[0-9]+$"))
        val collector = collectorFor(step)
        collector.onCookies("https://login.example.org/", "c_user=abc")
        assertThat(collector.state.canFinishByHand).isTrue()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        collector.onCookies("https://login.example.org/", "c_user=123")
        assertThat(collector.state.readyForAutoSubmit).isTrue()
        // A failing value never replaces a passing one.
        collector.onCookies("https://login.example.org/", "c_user=def")
        assertThat(collector.state.values.asMap()["c_user"]).isEqualTo("123")
    }

    @Test
    fun `a pattern that cannot be compiled is ignored`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a"), pattern = "(?U)x"))
        val collector = collectorFor(step)
        collector.onCookies("https://login.example.org/", "a=anything")
        assertThat(collector.state.readyForAutoSubmit).isTrue()
    }

    @Test
    fun `a wait pattern that cannot be compiled leaves only Done`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a")), waitForUrlPattern = "(unclosed")
        val collector = collectorFor(step)
        collector.onCookies("https://login.example.org/", "a=1")
        collector.onPageUrl("https://www.example.org/(unclosed")
        assertThat(collector.state.canFinishByHand).isTrue()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
    }

    @Test
    fun `optional fields do not block, but nothing collected is never ready`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a"), required = false))
        val collector = collectorFor(step)
        assertThat(collector.state.canFinishByHand).isFalse()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        collector.onCookies("https://login.example.org/", "a=1")
        assertThat(collector.state.canFinishByHand).isTrue()
    }

    @Test
    fun `sources the web view cannot read are skipped`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a"), aSource(CookieSourceType.COOKIE, "a")))
        val collector = collectorFor(step) { it.isCollectable(WebFeatures.NONE) }
        collector.onLocalStorage("https://login.example.org", "a", "from-storage")
        assertThat(collector.state.values.isEmpty()).isTrue()
        collector.onCookies("https://login.example.org/", "a=from-cookie")
        assertThat(collector.state.values.asMap()).containsExactly("a", "from-cookie")
    }

    @Test
    fun `values over the size cap are dropped`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a")))
        val collector = collectorFor(step)
        collector.onLocalStorage("https://login.example.org", "a", "x".repeat(CookieLoginCollector.MAX_VALUE_LENGTH + 1))
        assertThat(collector.state.values.isEmpty()).isTrue()
    }

    @Test
    fun `the cookie header parser keeps values as they are`() {
        assertThat(CookieLoginCollector.parseCookieHeader("a=1; b = 2 ;c==x; d; =e; a=again; f="))
            .containsExactly("a", "1", "b", "2", "c", "=x", "f", "").inOrder()
    }

    @Test
    fun `clear forgets every value and the version moves on every change`() {
        val collector = collectorFor(metaStep)
        val start = collector.version
        collector.onCookies("https://www.example.org/", "c_user=1")
        assertThat(collector.version).isGreaterThan(start)
        collector.clear()
        assertThat(collector.state.values.isEmpty()).isTrue()
    }

    @Test
    fun `the text forms show field IDs and lengths only`() {
        val collector = collectorFor(metaStep)
        collector.onCookies("https://www.example.org/", "c_user=12345; xs=very-secret-session")
        val text = collector.toString() + collector.state.toString() + collector.state.values.toString()
        assertThat(text).doesNotContain("very-secret-session")
        assertThat(text).doesNotContain("12345")
        assertThat(collector.state.values.toString()).isEqualTo("CollectedValues(c_user=<5 chars>, xs=<19 chars>)")
    }
}

class RedirectCaptureTest {
    @Test
    fun `main-frame navigations count, including app schemes the policy blocks`() {
        assertThat(RedirectCapture.counts("https://example.org/done", isForMainFrame = true)).isTrue()
        assertThat(RedirectCapture.counts("example-app://auth?code=x", isForMainFrame = true)).isTrue()
        assertThat(RedirectCapture.counts("https://example.org/frame", isForMainFrame = false)).isFalse()
        assertThat(RedirectCapture.counts("javascript:alert(1)", isForMainFrame = true)).isFalse()
        assertThat(RedirectCapture.counts(" JavaScript:alert(1)", isForMainFrame = true)).isFalse()
        assertThat(RedirectCapture.counts("data:text/html,x", isForMainFrame = true)).isFalse()
        assertThat(RedirectCapture.counts("no-scheme", isForMainFrame = true)).isFalse()
        assertThat(RedirectCapture.counts("https://example.org/" + "a".repeat(UrlPolicy.MAX_URL_LENGTH), isForMainFrame = true)).isFalse()
    }
}
