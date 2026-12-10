/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import ca.gureet.stonechat.features.networks.impl.client.LoginStep

/**
 * M15: what the web sign-in screen needs to open one step's page. [key] changes with every new step (and every new
 * `txn_id`), so the screen starts each step with a fresh web view and a fresh collector. [host] is the login URL's host
 * as the host bar shows it before the first page has loaded. The step carries the bridge's scripts and initial cookies:
 * none of it is in `toString`.
 */
class WebLoginPage internal constructor(
    internal val key: String,
    internal val step: LoginStep.Cookies,
    val host: String,
    internal val isDebug: Boolean,
    internal val features: WebFeatures,
) {
    /** True when the bridge asked for the page to run where the person cannot see it (brief, decision 11). */
    val hidden: Boolean get() = step.hidden

    override fun toString() = "WebLoginPage(host=$host, hidden=$hidden)"

    override fun equals(other: Any?) = other is WebLoginPage && other.key == key && other.host == host && other.isDebug == isDebug &&
        other.features == features && other.step == step

    override fun hashCode() = key.hashCode()
}
