/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.CookieSource
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import ca.gureet.stonechat.features.networks.impl.login.WebRefusalReason

/**
 * M15: what the installed web view can do (brief, decision 6). Asked with `WebViewFeature.isFeatureSupported` on the
 * phone; [ALL] in tests and previews.
 */
internal data class WebFeatures(
    /** `WEB_MESSAGE_LISTENER`: needed for local storage and `extract_js`. */
    val webMessageListener: Boolean,
    /** `DOCUMENT_START_SCRIPT`: needed for `init_js`. */
    val documentStartScript: Boolean,
    /** `MULTI_PROFILE`: the login runs in its own profile; without it, all web view data is wiped before and after. */
    val multiProfile: Boolean,
) {
    companion object {
        val ALL = WebFeatures(webMessageListener = true, documentStartScript = true, multiProfile = true)
        val NONE = WebFeatures(webMessageListener = false, documentStartScript = false, multiProfile = false)
    }
}

/** Whether Stonechat can read a value from this source with the web view it has. */
internal fun CookieSource.isCollectable(features: WebFeatures): Boolean = when (type) {
    CookieSourceType.COOKIE, CookieSourceType.REQUEST_HEADER, CookieSourceType.REDIRECT_URL -> true
    CookieSourceType.LOCAL_STORAGE -> features.webMessageListener
    // A web view cannot read request bodies; `special` names client-specific handling Stonechat does not have.
    CookieSourceType.REQUEST_BODY, CookieSourceType.SPECIAL, CookieSourceType.UNKNOWN -> false
}

/** Whether the step's `extract_js` can run (it reports back through the message listener). */
internal fun LoginStep.Cookies.canRunExtractJs(features: WebFeatures) = extractJs != null && features.webMessageListener

/** Whether the step's `init_js` can run. */
internal fun LoginStep.Cookies.canRunInitJs(features: WebFeatures) = initJs != null && features.documentStartScript

/**
 * Why a cookie step cannot run, or null when it can (brief, decision 4), checked before the page loads:
 *
 * - no fields (the old M3 shape decodes to none) → [WebRefusalReason.NO_FIELDS];
 * - the login URL is not one [UrlPolicy] allows → [WebRefusalReason.URL_BLOCKED];
 * - a required field whose every source is one Stonechat cannot collect → [WebRefusalReason.SOURCES_NOT_COLLECTABLE],
 *   unless the step's `extract_js` can run: the bridge's script may return any field ("fields that are not present in
 *   the promise result must be extracted another way");
 * - `js_required` and a script the web view cannot run → [WebRefusalReason.JS_REQUIRED_UNSUPPORTED].
 */
internal fun checkCookieStep(step: LoginStep.Cookies, features: WebFeatures, isDebug: Boolean): WebRefusalReason? {
    if (step.fields.isEmpty()) return WebRefusalReason.NO_FIELDS
    if (UrlPolicy.check(step.url, isDebug) !is UrlPolicy.Decision.Allowed) return WebRefusalReason.URL_BLOCKED
    if (step.jsRequired) {
        val extractMissing = step.extractJs != null && !step.canRunExtractJs(features)
        val initMissing = step.initJs != null && !step.canRunInitJs(features)
        if (extractMissing || initMissing) return WebRefusalReason.JS_REQUIRED_UNSUPPORTED
    }
    val extractCanFill = step.canRunExtractJs(features)
    val stuck = step.fields.any { field -> field.required && field.sources.none { it.isCollectable(features) } }
    if (stuck && !extractCanFill) return WebRefusalReason.SOURCES_NOT_COLLECTABLE
    return null
}
