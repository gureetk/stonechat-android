/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.discovery

import ca.gureet.stonechat.features.networks.impl.http.awaitAnswer
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "StonechatBridges"
private const val WELL_KNOWN_PATH = ".well-known/matrix/mautrix"
private const val BRIDGES_KEY = "fi.mau.bridges"
internal const val MAX_BRIDGES = 20
private const val MAX_WELL_KNOWN_BYTES = 64L * 1024L

/**
 * The bridge URLs the homeserver listed in this run of the app, as discovery keeps them. Only these may receive
 * the token: a URL from the saved file, or one a caller made up, is refused until discovery lists it again.
 * One per session, shared by [BridgeDiscovery] and the provisioning client.
 */
internal class DiscoveredBridges {
    @Volatile
    private var urls: Set<String> = emptySet()

    /** Bridges the user added by hand and confirmed (owner decision, 2026-12-07). Always https. */
    @Volatile
    private var manualUrls: Set<String> = emptySet()

    fun contains(bridgeUrl: String): Boolean = bridgeUrl in urls || bridgeUrl in manualUrls

    /** Replaces the bridges the user added by hand. Only https URLs that pass [sanitizeBridgeUrl] are kept. */
    fun setManual(bridgeUrls: Collection<String>) {
        manualUrls = bridgeUrls.mapNotNull { sanitizeBridgeUrl(it, allowCleartext = false) }.toSet()
    }

    fun update(result: DiscoveryResult) {
        when (result) {
            is DiscoveryResult.Found -> urls = result.bridgeUrls.toSet()
            DiscoveryResult.NonePublished -> urls = emptySet()
            // Keep what this run already learnt.
            DiscoveryResult.CouldNotAsk -> Unit
        }
    }
}

/** What the homeserver publishes about its bridges. */
internal sealed interface DiscoveryResult {
    /** At least one usable bridge URL. */
    data class Found(val bridgeUrls: List<String>) : DiscoveryResult

    /** Every place answered cleanly (a 404 included), and none gave a usable list. Only then may known bridges be forgotten. */
    data object NonePublished : DiscoveryResult

    /**
     * No usable list, and at least one place could not be asked: offline, timeout, TLS error, a server error,
     * 408, 429, a redirect, or a 200 whose body is not JSON (a captive portal). Known data must be kept.
     */
    data object CouldNotAsk : DiscoveryResult
}

/**
 * Finds the bridges published by the user's own homeserver in `/.well-known/matrix/mautrix`.
 *
 * Only the URLs this returns may ever receive the user's access token, so the list is filtered here.
 * [allowCleartext] lets `http://` bridge URLs through. It is on only in debug builds and tests.
 * Never throws, except [CancellationException].
 */
internal class BridgeDiscovery(
    httpClient: OkHttpClient,
    private val allowCleartext: Boolean,
    timeoutSeconds: Long = 10,
    private val discovered: DiscoveredBridges? = null,
) {
    // No auth header is ever sent here. The call timeout bounds connect, TLS and read together.
    // A redirect is not followed: it counts as "could not ask".
    private val client = httpClient.newBuilder()
        .callTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun discover(serverName: String?, homeserverUrl: String?): DiscoveryResult =
        discoverAt(wellKnownLocations(serverName, homeserverUrl, allowCleartext))

    /** Asks each well-known URL in order. The first one with a usable list wins. */
    suspend fun discoverAt(locations: List<HttpUrl>): DiscoveryResult =
        findAt(locations).also { discovered?.update(it) }

    private suspend fun findAt(locations: List<HttpUrl>): DiscoveryResult {
        var anyFailure = locations.isEmpty()
        for (location in locations) {
            when (val answer = fetch(location)) {
                is FetchAnswer.List -> {
                    val urls = sanitizeBridgeUrls(answer.entries, allowCleartext)
                    if (urls.isNotEmpty()) return DiscoveryResult.Found(urls)
                }
                FetchAnswer.Answered -> Unit
                FetchAnswer.Failed -> anyFailure = true
            }
        }
        return if (anyFailure) DiscoveryResult.CouldNotAsk else DiscoveryResult.NonePublished
    }

    private sealed interface FetchAnswer {
        data class List(val entries: kotlin.collections.List<String>) : FetchAnswer
        data object Answered : FetchAnswer
        data object Failed : FetchAnswer
    }

    private suspend fun fetch(url: HttpUrl): FetchAnswer {
        val request = Request.Builder().url(url).get().header("Accept", "application/json").build()
        return try {
            val answer = client.newCall(request).awaitAnswer(MAX_WELL_KNOWN_BYTES)
            Timber.tag(TAG).d("well-known ${url.host}: HTTP ${answer.code}")
            when (answer.code) {
                in 200..299 -> when (val parsed = parseWellKnown(answer.body)) {
                    WellKnown.NotJson -> FetchAnswer.Failed
                    WellKnown.NoList -> FetchAnswer.Answered
                    is WellKnown.Entries -> FetchAnswer.List(parsed.urls)
                }
                // Only "there is no such file" is an answer. Anything else (a redirect, 401, 403, 407 from a proxy
                // or a firewall, 408, 429, 5xx) may be transient: try again later, forget nothing.
                404, 410 -> FetchAnswer.Answered
                else -> FetchAnswer.Failed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Timber.tag(TAG).d("well-known ${url.host}: ${e.javaClass.simpleName}")
            FetchAnswer.Failed
        } catch (e: IllegalStateException) {
            Timber.tag(TAG).d("well-known ${url.host}: ${e.javaClass.simpleName}")
            FetchAnswer.Failed
        }
    }
}

/**
 * The places to ask, in order: the server name of the user's Matrix ID over https, then the homeserver URL.
 * Either can be null. Duplicates are asked once. An `http://` homeserver URL is asked only when [allowCleartext],
 * because a list read over cleartext could name any bridge, and that bridge would get the token.
 */
internal fun wellKnownLocations(serverName: String?, homeserverUrl: String?, allowCleartext: Boolean): List<HttpUrl> {
    val bases = buildList {
        // A server name is a host and an optional port. Anything that could end the host early is refused.
        serverName?.trim()?.takeIf { name -> name.isNotEmpty() && name.none { it in "/\\@?#" || it.isWhitespace() } }?.let { add("https://$it") }
        homeserverUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
    }
    return bases.mapNotNull { base ->
        val url = base.toHttpUrlOrNull() ?: return@mapNotNull null
        if (!url.isHttps && !allowCleartext) return@mapNotNull null
        url.newBuilder()
            .username("")
            .password("")
            .encodedPath("/")
            .query(null)
            .fragment(null)
            .addPathSegments(WELL_KNOWN_PATH)
            .build()
    }.distinct()
}

internal sealed interface WellKnown {
    /** Not a JSON object: a captive portal, an HTML error page, a cut-off answer. */
    data object NotJson : WellKnown

    /** A JSON object without a usable `fi.mau.bridges` list. `fi.mau.external_bridge_servers` is ignored on purpose. */
    data object NoList : WellKnown

    data class Entries(val urls: List<String>) : WellKnown
}

/** Reads the bridge list from the well-known file. */
internal fun parseWellKnown(body: String): WellKnown {
    val root = try {
        Json.parseToJsonElement(body)
    } catch (e: IllegalArgumentException) {
        // kotlinx.serialization's SerializationException is an IllegalArgumentException.
        return WellKnown.NotJson
    }
    if (root !is JsonObject) return WellKnown.NotJson
    val list = root[BRIDGES_KEY] as? JsonArray ?: return WellKnown.NoList
    return WellKnown.Entries(list.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content })
}

/**
 * Keeps only URLs that may receive the access token: https (or http when [allowCleartext]),
 * no user info, no fragment, no query. Trailing slashes are removed, duplicates dropped, at most [MAX_BRIDGES] kept.
 */
internal fun sanitizeBridgeUrls(entries: List<String>, allowCleartext: Boolean): List<String> {
    return entries.asSequence()
        .mapNotNull { sanitizeBridgeUrl(it, allowCleartext) }
        .distinct()
        .take(MAX_BRIDGES)
        .toList()
}

/** One bridge URL as [sanitizeBridgeUrls] keeps it, or null when it may not receive the token. */
internal fun sanitizeBridgeUrl(entry: String, allowCleartext: Boolean): String? {
    val trimmed = entry.trim()
    val schemeOk = trimmed.startsWith("https://", ignoreCase = true) || (allowCleartext && trimmed.startsWith("http://", ignoreCase = true))
    if (!schemeOk) return null
    // Checked on the raw text, because OkHttp resolves `.` and `..` while it parses.
    if (rawPathSegments(trimmed).any { it.isNotEmpty() && isUnsafePathSegment(it) }) return null
    val url = trimmed.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.fragment != null || url.query != null) return null
    if (url.pathSegments.any { isUnsafePathSegment(it) && it.isNotEmpty() }) return null
    return url.toString().trimEnd('/')
}

/** The path of [url] split on `/` and `\` (which OkHttp also treats as a separator), before any normalisation. */
private fun rawPathSegments(url: String): List<String> {
    val afterScheme = url.substringAfter("://")
    val pathStart = afterScheme.indexOfFirst { it == '/' || it == '\\' }
    if (pathStart < 0) return emptyList()
    return afterScheme.substring(pathStart + 1).substringBefore('?').substringBefore('#').split('/', '\\')
}

/** Empty, `.` or `..` (also percent-encoded): OkHttp drops or resolves these, which could move a call out of its path. */
internal fun isUnsafePathSegment(segment: String): Boolean {
    val decoded = segment.replace("%2e", ".", ignoreCase = true)
    return decoded.isBlank() || decoded.all { it == '.' }
}
