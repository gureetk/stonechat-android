/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * M15 audit (Neon 4, 5, 7): the site a web sign-in belongs to, worked out from the login page's host.
 *
 * - [host]: the login page's host, lower case, no trailing dot.
 * - [registrableDomain]: the part of it a person registers (`example.co.uk` for `login.example.co.uk`), from the Public
 *   Suffix List, or null when the list is not available or the host has none (`localhost`). When it is null, the site
 *   shrinks to the login host and its subdomains: never wider.
 *
 * Pure Kotlin; the suffix lookup is passed in so tests do not depend on the list.
 */
internal class LoginSite(val host: String, val registrableDomain: String?) {
    /** [otherHost] is the login host, a subdomain of it, or inside the login host's registrable domain. */
    fun contains(otherHost: String): Boolean {
        val h = normalise(otherHost)
        if (h.isEmpty()) return false
        if (isSameOrSubdomain(h, host)) return true
        val site = registrableDomain ?: return false
        return isSameOrSubdomain(h, site)
    }

    /**
     * An initial cookie's `Domain` may be the login host, or a parent of it that is still inside its registrable domain
     * (so never a public suffix such as `co.uk` or `github.io`, and never an unrelated site).
     */
    fun allowsCookieDomain(domain: String): Boolean {
        val d = normalise(domain)
        if (d.isEmpty()) return false
        if (d == host) return true
        val site = registrableDomain ?: return false
        return host.endsWith(".$d") && isSameOrSubdomain(d, site)
    }

    override fun toString() = "LoginSite(host=$host, registrableDomain=$registrableDomain)"

    companion object {
        /** The site of the login page [url], or null when it has no host. */
        fun of(url: String, registrable: (String) -> String? = PublicSuffix::registrableDomain): LoginSite? {
            val host = url.toHttpUrlOrNull()?.host?.let(::normalise)?.takeIf { it.isNotEmpty() } ?: return null
            if (':' in host) return LoginSite(host, null)
            val site = registrable(host)?.let(::normalise)?.takeIf { it.isNotEmpty() && isSameOrSubdomain(host, it) }
            return LoginSite(host, site)
        }

        private fun normalise(host: String) = host.trim().trimStart('.').trimEnd('.').lowercase()

        private fun isSameOrSubdomain(host: String, domain: String) = host == domain || host.endsWith(".$domain")
    }
}

/** M15 audit: OkHttp's copy of the Public Suffix List. */
internal object PublicSuffix {
    /**
     * The registrable domain of [host] (OkHttp's `topPrivateDomain`), or null: the host is a public suffix itself, is
     * not under any listed suffix, or the list could not be loaded. OkHttp loads it from the app's assets once, through
     * its startup initializer; on a plain JVM (unit tests) it is not available and this answers null.
     */
    fun registrableDomain(host: String): String? = try {
        "https://$host/".toHttpUrlOrNull()?.topPrivateDomain()
    } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
        null
    }
}
