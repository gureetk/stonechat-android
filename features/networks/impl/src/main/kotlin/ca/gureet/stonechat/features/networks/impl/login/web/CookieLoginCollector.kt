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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where a collected value came from. */
internal enum class CollectedFrom { COOKIE, LOCAL_STORAGE, REQUEST_HEADER, REDIRECT_URL, EXTRACT_JS }

/**
 * What [CookieLoginCollector] has so far.
 *
 * - [values]: one value per field ID that has one.
 * - [missingRequired]: required field IDs with no value yet.
 * - [urlMatched]: the step's `wait_for_url_pattern` has matched a page this screen showed (always true when the step
 *   has none; never when its pattern could not be compiled, so such a step finishes only by hand).
 * - [readyForAutoSubmit]: every required field has a value that also matches the field's pattern, at least one value
 *   exists, and [urlMatched].
 * - [canFinishByHand]: every required field has a value (patterns aside: the bridge makes the final call) and at least
 *   one value exists. The "Done" button.
 */
internal data class CollectorState(
    val values: CollectedValues,
    val sources: Map<String, CollectedFrom>,
    val missingRequired: Set<String>,
    val urlMatched: Boolean,
    val readyForAutoSubmit: Boolean,
    val canFinishByHand: Boolean,
) {
    override fun toString() = "CollectorState(values=$values, missingRequired=$missingRequired, urlMatched=$urlMatched, " +
        "ready=$readyForAutoSubmit, canFinishByHand=$canFinishByHand)"
}

/**
 * M15: turns what the web page gives into the values the bridge asked for (brief, Part 2). Pure Kotlin: the web view
 * screen feeds it events and reads [state].
 *
 * Rules:
 * - A field has a value once any one of its sources gives one ("only one of these needs to be used").
 * - A cookie source matches by name and by `cookie_domain` (a leading dot ignored, subdomains match; no domain matches
 *   any page). A header or redirect source applies only to URLs its `request_url_regex` matches (none: any URL; one
 *   that cannot be compiled: no URL, so a broken filter never widens what is read).
 * - A later non-empty value replaces an earlier one, except that a value failing the field's pattern never replaces one
 *   that passes it. Empty values do not count. Values are kept as received (not URL-decoded), and a value longer than
 *   [MAX_VALUE_LENGTH] is dropped.
 * - Patterns are advisory ([GoRegex]): a pattern that cannot be compiled is ignored (every value passes); a value that
 *   fails it, or whose check gave up, is kept but is not enough for an automatic submit.
 * - [onExtractResult] fills fields by ID from the bridge's script.
 *
 * Each `on…` call returns true when [state] changed. Not thread-safe: call it from one thread (the main thread).
 */
internal class CookieLoginCollector(
    private val step: LoginStep.Cookies,
    /** Sources this web view can read; others are skipped. */
    private val isCollectable: (CookieSource) -> Boolean = { true },
) {
    private class Entry(val value: String, val from: CollectedFrom, val matchesPattern: Boolean)

    private val fieldsById: Map<String, CookieField> = step.fields.associateBy { it.id }
    private val fieldPatterns: Map<String, GoRegex?> = step.fields.associate { it.id to GoRegex.compile(it.pattern) }
    private val urlFilters = HashMap<String, GoRegex?>()
    private val waitPattern: GoRegex? = GoRegex.compile(step.waitForUrlPattern)
    private val entries = LinkedHashMap<String, Entry>()
    private var urlMatched = step.waitForUrlPattern == null

    /** Increases with every change; the screen waits for it to settle before an automatic submit. */
    var version: Int = 0
        private set

    var state: CollectorState = computeState()
        private set

    /**
     * Cookies the web view has for [pageOrDomainUrl], as `CookieManager.getCookie` gives them: `a=b; c=d`. The host
     * of [pageOrDomainUrl] is matched against each source's `cookie_domain`.
     */
    fun onCookies(pageOrDomainUrl: String, cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrEmpty()) return false
        val host = pageOrDomainUrl.toHttpUrlOrNull()?.host ?: return false
        val cookies = parseCookieHeader(cookieHeader)
        if (cookies.isEmpty()) return false
        return offer(CollectedFrom.COOKIE) { source ->
            if (source.type != CookieSourceType.COOKIE) return@offer null
            if (source.cookieDomain != null && !hostMatchesDomain(host, source.cookieDomain)) return@offer null
            cookies[source.name]
        }
    }

    /** A local-storage value read from the login page's own origin. */
    fun onLocalStorage(origin: String, key: String, value: String?): Boolean {
        if (origin.isEmpty()) return false
        return offer(CollectedFrom.LOCAL_STORAGE) { source -> value.takeIf { source.type == CookieSourceType.LOCAL_STORAGE && source.name == key } }
    }

    /** A request header the page sent. Header names are compared without case. */
    fun onRequestHeader(requestUrl: String, name: String, value: String?): Boolean = offer(CollectedFrom.REQUEST_HEADER) { source ->
        value.takeIf { source.type == CookieSourceType.REQUEST_HEADER && source.name.equals(name, ignoreCase = true) && urlAllowed(source, requestUrl) }
    }

    /** A main-frame navigation ([RedirectCapture] decides which). The value is the address itself. */
    fun onRedirect(url: String): Boolean = offer(CollectedFrom.REDIRECT_URL) { source ->
        url.takeIf { source.type == CookieSourceType.REDIRECT_URL && urlAllowed(source, url) }
    }

    /** The object `extract_js` resolved to, possibly partial: field ID to value. Unknown IDs are ignored. */
    fun onExtractResult(result: Map<String, String>): Boolean {
        var changed = false
        for ((id, value) in result) {
            if (id in fieldsById) changed = put(id, value, CollectedFrom.EXTRACT_JS) || changed
        }
        return changed.also { if (it) changed() }
    }

    /** The page now shown, for `wait_for_url_pattern`. Once matched, it stays matched. */
    fun onPageUrl(url: String): Boolean {
        if (urlMatched || waitPattern == null) return false
        if (!waitPattern.matches(url)) return false
        urlMatched = true
        changed()
        return true
    }

    /** Which header names the screen should read, and for which request URLs ([wantsHeaderFrom]). */
    val headerNames: Set<String> = step.fields.flatMap { it.sources }
        .filter { it.type == CookieSourceType.REQUEST_HEADER && isCollectable(it) }
        .map { it.name.lowercase() }
        .toSet()

    /** True when some header source applies to [requestUrl]. Cheap enough for every request. */
    fun wantsHeaderFrom(requestUrl: String): Boolean = headerNames.isNotEmpty() && step.fields.any { field ->
        field.sources.any { it.type == CookieSourceType.REQUEST_HEADER && isCollectable(it) && urlAllowed(it, requestUrl) }
    }

    /** Forgets every value. Called when the step ends, however it ends. */
    fun clear() {
        entries.clear()
        changed()
    }

    private fun offer(from: CollectedFrom, valueFor: (CookieSource) -> String?): Boolean {
        var changed = false
        for (field in step.fields) {
            for (source in field.sources) {
                if (!isCollectable(source)) continue
                val value = valueFor(source) ?: continue
                changed = put(field.id, value, from) || changed
            }
        }
        return changed.also { if (it) changed() }
    }

    private fun put(id: String, value: String, from: CollectedFrom): Boolean {
        if (value.isEmpty() || value.length > MAX_VALUE_LENGTH) return false
        val pattern = fieldPatterns[id]
        val matches = pattern == null || pattern.match(value) == GoRegex.Match.YES
        val current = entries[id]
        if (current != null) {
            if (current.value == value) return false
            if (current.matchesPattern && !matches) return false
        }
        entries[id] = Entry(value, from, matches)
        return true
    }

    private fun urlAllowed(source: CookieSource, url: String): Boolean {
        val regex = source.requestUrlRegex ?: return true
        val compiled = urlFilters.getOrPut(regex) { GoRegex.compile(regex) } ?: return false
        return compiled.matches(url)
    }

    private fun changed() {
        version++
        state = computeState()
    }

    private fun computeState(): CollectorState {
        val required = step.fields.filter { it.required }
        val missing = required.filter { it.id !in entries }.map { it.id }.toSet()
        val allRequiredMatch = required.all { entries[it.id]?.matchesPattern == true }
        val hasAny = entries.isNotEmpty()
        return CollectorState(
            values = CollectedValues(entries.mapValues { it.value.value }),
            sources = entries.mapValues { it.value.from },
            missingRequired = missing,
            urlMatched = urlMatched,
            readyForAutoSubmit = hasAny && allRequiredMatch && urlMatched,
            canFinishByHand = hasAny && missing.isEmpty(),
        )
    }

    override fun toString() = "CookieLoginCollector(state=$state)"

    companion object {
        /** The largest value kept: 64 KiB, the size cap of a message from the page. */
        const val MAX_VALUE_LENGTH = 64 * 1024

        /** `a=b; c=d` into a map. A part without `=` is skipped; the first of two cookies with one name wins. */
        fun parseCookieHeader(header: String): Map<String, String> {
            val result = LinkedHashMap<String, String>()
            for (part in header.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val name = part.substring(0, eq).trim()
                if (name.isEmpty() || name in result) continue
                result[name] = part.substring(eq + 1).trim()
            }
            return result
        }

        /** [host] is [domain] or a subdomain of it. A leading dot on [domain] is ignored; case is ignored. */
        fun hostMatchesDomain(host: String, domain: String): Boolean {
            val d = domain.trim().trimStart('.').trimEnd('.').lowercase()
            if (d.isEmpty()) return false
            val h = host.trimEnd('.').lowercase()
            return h == d || h.endsWith(".$d")
        }
    }
}

/**
 * M15: which navigations count as a "redirect URL" source's value. A main-frame navigation (the first load, a link, a
 * server redirect, a script), including one [UrlPolicy] blocks and that is never loaded: a sign-in often ends by
 * redirecting to an app's own scheme, and that address is exactly what the bridge wants. Never a `javascript:` or
 * `data:` address (content, not an address), never a subframe, and never one longer than [UrlPolicy.MAX_URL_LENGTH].
 */
internal object RedirectCapture {
    fun counts(url: String, isForMainFrame: Boolean): Boolean {
        if (!isForMainFrame || url.isEmpty() || url.length > UrlPolicy.MAX_URL_LENGTH) return false
        val scheme = url.substringBefore(':', missingDelimiterValue = "").trim().lowercase()
        return scheme.isNotEmpty() && scheme != "javascript" && scheme != "data"
    }
}
