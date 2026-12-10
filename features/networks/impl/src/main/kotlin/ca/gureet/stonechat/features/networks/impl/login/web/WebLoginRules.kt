/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep

/**
 * M15 audit: the decisions [WebLoginController] makes, moved out of it so they are unit-tested without a web view:
 * which addresses cookies are read from, which messages from the page are taken, and which requests' headers are read.
 */
internal class WebLoginRules(
    private val step: LoginStep.Cookies,
    private val collector: CookieLoginCollector,
    private val features: WebFeatures,
    private val isDebug: Boolean,
) {
    /** The login page's origin, for the message listener and `init_js`. */
    val loginOrigin: String? = WebScripts.originOf(step.url)

    /** Local-storage keys some readable source asks for. */
    val localStorageKeys: Set<String> = step.fields.flatMap { it.sources }
        .filter { it.type == CookieSourceType.LOCAL_STORAGE && it.isCollectable(features) }
        .map { it.name }
        .toSet()

    /**
     * M15 audit (Neon 7): the addresses cookies are read from with `CookieManager.getCookie`: each cookie source's
     * domain (`cookie_domain`, or the login host), as `https://<domain>/` (`http` for the rig's hosts in debug builds),
     * and the login URL itself, for cookies set on its path. Never the page that happens to be shown.
     */
    val cookieReadUrls: List<String> = buildList {
        step.fields.flatMap { it.sources }
            .filter { it.type == CookieSourceType.COOKIE && it.isCollectable(features) }
            .mapNotNull { collector.cookieDomainOf(it) }
            .distinct()
            .forEach { domain -> add("${if (isDebug && domain in UrlPolicy.DEBUG_RIG_HOSTS) "http" else "https"}://$domain/") }
        if (isNotEmpty()) add(step.url)
    }.distinct().filter { isAllowed(it) }

    /**
     * M15 audit (Neon 9): a message is taken only from a main frame whose origin is the login page's own. The listener
     * is already limited to that origin; this checks it again on read.
     */
    fun acceptsMessage(sourceOrigin: String?, isMainFrame: Boolean): Boolean {
        if (!isMainFrame || sourceOrigin == null) return false
        val login = loginOrigin ?: return false
        return WebScripts.originOf(sourceOrigin) == login
    }

    /**
     * Whether the main frame is on the login site (M15 audit S6): true from the start (the login URL), then set by
     * [onMainFrameAt] as pages start. Header and redirect values are taken only while it is, so a page of another site
     * that the person moved to (or that a link or redirect brought in) cannot supply a value. Volatile: read on the web
     * view's background thread.
     */
    @Volatile
    var mainFrameOnLoginSite: Boolean = isOnLoginSite(step.url)
        private set

    /**
     * A main-frame page is starting or its history entry changed: where the main frame is now. A blocked address (about
     * to be stopped) counts as another site.
     */
    fun onMainFrameAt(url: String) {
        mainFrameOnLoginSite = isOnLoginSite(url)
    }

    /**
     * Whether a request's headers are worth reading: some header source exists, the main frame is on the login site
     * (M15 audit S6) and the request goes to the login site (M15 audit, Neon 5). Safe on the web view's background thread.
     */
    fun readsHeadersOf(requestUrl: String): Boolean =
        collector.headerNames.isNotEmpty() && mainFrameOnLoginSite && collector.isOnLoginSite(requestUrl)

    /** Whether a main-frame address may be taken as a "redirect URL" value: only while the main frame is on the login site (M15 audit S6). */
    val readsRedirects: Boolean get() = mainFrameOnLoginSite

    /**
     * Whether the bridge's scripts (`extract_js`, and the local-storage reader) may run on the page at [url] (M15 audit S3):
     * only on the login page's own origin, where the message listener and `init_js` are. Anywhere else they would run in
     * a site the person was never going to give the bridge's code, with no way to send a result back.
     */
    fun runsScriptsOn(url: String?): Boolean {
        val login = loginOrigin ?: return false
        return url != null && isAllowed(url) && WebScripts.originOf(url) == login
    }

    private fun isOnLoginSite(url: String) = isAllowed(url) && collector.isOnLoginSite(url)

    fun isAllowed(url: String) = UrlPolicy.check(url, isDebug) is UrlPolicy.Decision.Allowed
}

/**
 * M15: what the page may load as its main frame, and the "blocked" notice (brief, decision 3; M15 audit, Neon 13).
 *
 * - A navigation to a blocked address is not made, and the notice shows.
 * - A page that starts at a blocked address (a server redirect or a form post the earlier checks did not see) is
 *   stopped and the view goes back; the notice shows.
 * - The next allowed page clears the notice, except the page the view went back to, so the person sees why.
 *
 * Main thread only.
 */
internal class WebNavigation(private val isDebug: Boolean) {
    sealed interface PageStart {
        /** Show the page; [host] goes in the host bar. */
        data class Show(val host: String) : PageStart

        /** Stop the page and go back one page. */
        data object StopAndGoBack : PageStart
    }

    var blockedNotice: Boolean = false
        private set

    private var wentBack = false

    /** `shouldOverrideUrlLoading` for a main frame: true when the navigation must not happen. */
    fun onNavigationRequest(url: String): Boolean {
        val blocked = hostOf(url) == null
        if (blocked) blockedNotice = true
        return blocked
    }

    /** A main-frame request to a blocked address was answered with an empty 403 (`shouldInterceptRequest`). */
    fun onBlockedRequest() {
        blockedNotice = true
    }

    /** `onPageStarted`. */
    fun onPageStarted(url: String): PageStart {
        val host = hostOf(url)
        if (host == null) {
            blockedNotice = true
            wentBack = true
            return PageStart.StopAndGoBack
        }
        if (wentBack) {
            wentBack = false
        } else {
            blockedNotice = false
        }
        return PageStart.Show(host)
    }

    /** The host to show for an allowed address, or null for a blocked one. */
    fun hostOf(url: String) = (UrlPolicy.check(url, isDebug) as? UrlPolicy.Decision.Allowed)?.host
}
