/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * M15: which addresses the cookie login's web view may load as a page (brief, decision 3). Applied to the login URL
 * before anything loads, and to every main-frame navigation.
 *
 * - `https` only, to a host name. Debug builds also allow `http` to the rig's hosts ([DEBUG_RIG_HOSTS]).
 * - No local names in any build (M15 audit): single-label hosts, `localhost`, `.local`, `.internal` and the like
 *   ([isLocalName]), except the rig's own hosts in debug builds.
 * - No IP-address hosts in release: IPv4 in any form Chromium accepts (`127.0.0.1`, `2130706433`, `0x7f000001`,
 *   `0177.1`: any host whose last label is a number, the URL Standard's "ends in a number" rule) and IPv6. Debug
 *   builds allow only the rig's own addresses.
 * - Every other scheme is blocked: `file`, `content`, `intent`, `market`, `javascript`, `data`, `about`, a custom
 *   app scheme, and a missing scheme.
 * - Longer than [MAX_URL_LENGTH] characters: blocked.
 *
 * The host is read with OkHttp's parser, which follows the URL Standard (as Chromium does): user info is not the host
 * (`https://good.example@evil.example` is judged as `evil.example`), the host is lower case, and an international
 * name is in its punycode form, which is also what the host bar shows.
 */
internal object UrlPolicy {
    const val MAX_URL_LENGTH = 2_048

    /** Hosts the rig is reached on: the emulator's own `localhost` (through `adb reverse`) and the host machine. */
    val DEBUG_RIG_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

    sealed interface Decision {
        /** [host] is the page's host as the host bar shows it. */
        data class Allowed(val host: String) : Decision

        data class Blocked(val reason: BlockReason) : Decision
    }

    enum class BlockReason {
        TOO_LONG,

        /** Not an `http` or `https` address, or not a valid one. */
        NOT_A_WEB_ADDRESS,

        /** `http` outside the debug rig. */
        NOT_SECURE,

        /** An IP address instead of a host name. */
        IP_ADDRESS,

        /** M15 audit (Neon 6): a name that only means something on this device or network (`localhost`, `router.local`, `intranet`). */
        LOCAL_NAME,
    }

    /** Last labels that name this device or a private network, never a public site. */
    private val LOCAL_SUFFIXES = listOf("localhost", "local", "internal", "intranet", "lan", "home", "corp", "localdomain", "home.arpa", "test", "invalid")

    /**
     * M15 audit (Neon 6): a single-label host (`intranet`), `localhost` and its subdomains, or a name under a suffix
     * reserved for private networks or tests (`.local`, `.internal`, `.lan`, `.home.arpa`, …). Refused in every build
     * except the rig's own hosts in debug builds.
     */
    fun isLocalName(host: String): Boolean {
        val name = host.trimEnd('.').lowercase()
        if (!name.contains('.')) return true
        return LOCAL_SUFFIXES.any { name == it || name.endsWith(".$it") }
    }

    private val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

    fun check(url: String, isDebug: Boolean): Decision {
        if (url.length > MAX_URL_LENGTH) return Decision.Blocked(BlockReason.TOO_LONG)
        // The scheme must be written plainly at the start: no spaces, tabs or line breaks before or inside it.
        val scheme = SCHEME.find(url)?.groupValues?.get(1)?.lowercase() ?: return Decision.Blocked(BlockReason.NOT_A_WEB_ADDRESS)
        if (scheme != "https" && scheme != "http") return Decision.Blocked(BlockReason.NOT_A_WEB_ADDRESS)
        val parsed = url.toHttpUrlOrNull() ?: return Decision.Blocked(BlockReason.NOT_A_WEB_ADDRESS)
        val host = parsed.host
        if (host.isEmpty()) return Decision.Blocked(BlockReason.NOT_A_WEB_ADDRESS)
        val isRigHost = isDebug && host in DEBUG_RIG_HOSTS
        if (isIpAddress(host) && !isRigHost) return Decision.Blocked(BlockReason.IP_ADDRESS)
        if (parsed.scheme == "http" && !isRigHost) return Decision.Blocked(BlockReason.NOT_SECURE)
        if (isLocalName(host) && !isRigHost) return Decision.Blocked(BlockReason.LOCAL_NAME)
        return Decision.Allowed(host)
    }

    /** The host to show for [url], or null when it has none that [check] would allow in a debug build. */
    fun displayHost(url: String?): String? {
        if (url == null || url.length > MAX_URL_LENGTH) return null
        val scheme = SCHEME.find(url)?.groupValues?.get(1)?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        return url.toHttpUrlOrNull()?.host?.takeIf { it.isNotEmpty() }
    }

    /**
     * IPv6 (OkHttp gives it without brackets, so it holds a `:`), or IPv4 in any form: the URL Standard treats a host
     * whose last label (ignoring one trailing dot) is a decimal number, or `0x` and hex digits, as an IPv4 address.
     */
    fun isIpAddress(host: String): Boolean {
        if (':' in host) return true
        val last = host.removeSuffix(".").substringAfterLast('.')
        if (last.isEmpty()) return false
        if (last.all { it in '0'..'9' }) return true
        val lower = last.lowercase()
        return lower.startsWith("0x") && lower.drop(2).all { it in '0'..'9' || it in 'a'..'f' }
    }
}
