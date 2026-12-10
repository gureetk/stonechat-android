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
        val collector = CookieLoginCollector(metaStep)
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
    fun `a cookie domain matches subdomains and ignores a leading dot, but not other domains`() {
        val collector = CookieLoginCollector(metaStep)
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
    fun `a source with no cookie domain takes the cookie from any page`() {
        val step = aCookieStep(aField("session", aSource(CookieSourceType.COOKIE, "session")))
        val collector = CookieLoginCollector(step)
        collector.onCookies("https://anything.example.net/", "session=s")
        assertThat(collector.state.values.asMap()).containsExactly("session", "s")
    }

    @Test
    fun `any one source is enough, and a later non-empty value replaces an earlier one`() {
        val collector = CookieLoginCollector(metaStep)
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
        val collector = CookieLoginCollector(metaStep)
        assertThat(collector.wantsHeaderFrom("https://www.example.org/graphql")).isTrue()
        assertThat(collector.wantsHeaderFrom("https://cdn.example.org/a.js")).isFalse()
        collector.onRequestHeader("https://cdn.example.org/a.js", "Authorization", "nope")
        assertThat(collector.state.values.asMap()).doesNotContainKey("token")
        collector.onRequestHeader("https://www.example.org/api/graphql/", "AUTHORIZATION", "Bearer t")
        assertThat(collector.state.values.asMap()["token"]).isEqualTo("Bearer t")
        assertThat(collector.headerNames).containsExactly("x-xs", "authorization")
    }

    @Test
    fun `a header source without a regex applies to every request, and one with a broken regex to none`() {
        val step = aCookieStep(
            aField("any", aSource(CookieSourceType.REQUEST_HEADER, "X-Any")),
            aField("broken", aSource(CookieSourceType.REQUEST_HEADER, "X-Broken", requestUrlRegex = "(unclosed"), required = false),
        )
        val collector = CookieLoginCollector(step)
        collector.onRequestHeader("https://x.example.net/", "X-Any", "a")
        collector.onRequestHeader("https://x.example.net/", "X-Broken", "b")
        assertThat(collector.state.values.asMap()).containsExactly("any", "a")
    }

    @Test
    fun `a redirect source takes the address of a matching navigation`() {
        val collector = CookieLoginCollector(metaStep)
        collector.onRedirect("https://www.example.org/next")
        assertThat(collector.state.values.asMap()).doesNotContainKey("code")
        collector.onRedirect("example-app://auth?code=abc")
        assertThat(collector.state.values.asMap()["code"]).isEqualTo("example-app://auth?code=abc")
    }

    @Test
    fun `local storage values fill their fields`() {
        val step = aCookieStep(
            aField("username", aSource(CookieSourceType.LOCAL_STORAGE, "username")),
            aField("password", aSource(CookieSourceType.LOCAL_STORAGE, "password")),
            url = "http://localhost:29330/pages/localstorage.html",
        )
        val collector = CookieLoginCollector(step)
        collector.onLocalStorage("http://localhost:29330", "username", "rig")
        assertThat(collector.state.canFinishByHand).isFalse()
        collector.onLocalStorage("http://localhost:29330", "password", "pw")
        collector.onLocalStorage("http://localhost:29330", "other", "x")
        assertThat(collector.state.values.asMap()).containsExactly("username", "rig", "password", "pw")
        // No wait pattern: ready as soon as the fields are.
        assertThat(collector.state.readyForAutoSubmit).isTrue()
    }

    @Test
    fun `the extract script fills fields by ID and unknown IDs are ignored`() {
        val collector = CookieLoginCollector(metaStep)
        assertThat(collector.onExtractResult(mapOf("c_user" to "7", "unknown" to "x", "xs" to ""))).isTrue()
        assertThat(collector.state.values.asMap()).containsExactly("c_user", "7")
        assertThat(collector.state.sources["c_user"]).isEqualTo(CollectedFrom.EXTRACT_JS)
    }

    @Test
    fun `a value failing the field's pattern is a fallback for Done, never for an automatic submit`() {
        val step = aCookieStep(aField("c_user", aSource(CookieSourceType.COOKIE, "c_user"), pattern = "^[0-9]+$"))
        val collector = CookieLoginCollector(step)
        collector.onCookies("https://www.example.org/", "c_user=abc")
        assertThat(collector.state.canFinishByHand).isTrue()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        collector.onCookies("https://www.example.org/", "c_user=123")
        assertThat(collector.state.readyForAutoSubmit).isTrue()
        // A failing value never replaces a passing one.
        collector.onCookies("https://www.example.org/", "c_user=def")
        assertThat(collector.state.values.asMap()["c_user"]).isEqualTo("123")
    }

    @Test
    fun `a pattern that cannot be compiled is ignored`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a"), pattern = "(?U)x"))
        val collector = CookieLoginCollector(step)
        collector.onCookies("https://www.example.org/", "a=anything")
        assertThat(collector.state.readyForAutoSubmit).isTrue()
    }

    @Test
    fun `a wait pattern that cannot be compiled leaves only Done`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a")), waitForUrlPattern = "(unclosed")
        val collector = CookieLoginCollector(step)
        collector.onCookies("https://www.example.org/", "a=1")
        collector.onPageUrl("https://www.example.org/(unclosed")
        assertThat(collector.state.canFinishByHand).isTrue()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
    }

    @Test
    fun `optional fields do not block, but nothing collected is never ready`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a"), required = false))
        val collector = CookieLoginCollector(step)
        assertThat(collector.state.canFinishByHand).isFalse()
        assertThat(collector.state.readyForAutoSubmit).isFalse()
        collector.onCookies("https://www.example.org/", "a=1")
        assertThat(collector.state.canFinishByHand).isTrue()
    }

    @Test
    fun `sources the web view cannot read are skipped`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a"), aSource(CookieSourceType.COOKIE, "a")))
        val collector = CookieLoginCollector(step) { it.isCollectable(WebFeatures.NONE) }
        collector.onLocalStorage("https://login.example.org", "a", "from-storage")
        assertThat(collector.state.values.isEmpty()).isTrue()
        collector.onCookies("https://login.example.org/", "a=from-cookie")
        assertThat(collector.state.values.asMap()).containsExactly("a", "from-cookie")
    }

    @Test
    fun `values over the size cap are dropped`() {
        val step = aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a")))
        val collector = CookieLoginCollector(step)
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
        val collector = CookieLoginCollector(metaStep)
        val start = collector.version
        collector.onCookies("https://www.example.org/", "c_user=1")
        assertThat(collector.version).isGreaterThan(start)
        collector.clear()
        assertThat(collector.state.values.isEmpty()).isTrue()
    }

    @Test
    fun `the text forms show field IDs and lengths only`() {
        val collector = CookieLoginCollector(metaStep)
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
