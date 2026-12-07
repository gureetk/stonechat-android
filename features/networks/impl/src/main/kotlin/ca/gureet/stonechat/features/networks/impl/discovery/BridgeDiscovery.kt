/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.discovery

import ca.gureet.stonechat.features.networks.impl.http.awaitResponse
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

/** What the homeserver publishes about its bridges. */
internal sealed interface DiscoveryResult {
    /** At least one usable bridge URL. */
    data class Found(val bridgeUrls: List<String>) : DiscoveryResult

    /** At least one place answered (a 404 included), and none gave a usable list. */
    data object NonePublished : DiscoveryResult

    /** No place answered: offline, timeout, TLS error or server error. */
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
) {
    // No auth header is ever sent here. The call timeout bounds connect, TLS and read together.
    private val client = httpClient.newBuilder().callTimeout(timeoutSeconds, TimeUnit.SECONDS).build()

    suspend fun discover(serverName: String?, homeserverUrl: String?): DiscoveryResult =
        discoverAt(wellKnownLocations(serverName, homeserverUrl))

    /** Asks each well-known URL in order. The first one with a usable list wins. */
    suspend fun discoverAt(locations: List<HttpUrl>): DiscoveryResult {
        var anyAnswer = false
        for (location in locations) {
            when (val answer = fetch(location)) {
                is FetchAnswer.List -> {
                    val urls = sanitizeBridgeUrls(answer.entries, allowCleartext)
                    if (urls.isNotEmpty()) return DiscoveryResult.Found(urls)
                    anyAnswer = true
                }
                FetchAnswer.Answered -> anyAnswer = true
                FetchAnswer.Failed -> Unit
            }
        }
        return if (anyAnswer) DiscoveryResult.NonePublished else DiscoveryResult.CouldNotAsk
    }

    private sealed interface FetchAnswer {
        data class List(val entries: kotlin.collections.List<String>) : FetchAnswer
        data object Answered : FetchAnswer
        data object Failed : FetchAnswer
    }

    private suspend fun fetch(url: HttpUrl): FetchAnswer {
        val request = Request.Builder().url(url).get().header("Accept", "application/json").build()
        return try {
            client.newCall(request).awaitResponse().use { response ->
                Timber.tag(TAG).d("well-known ${url.host}: HTTP ${response.code}")
                when {
                    response.code >= 500 -> FetchAnswer.Failed
                    !response.isSuccessful -> FetchAnswer.Answered
                    else -> parseWellKnown(response.body.string())?.let { FetchAnswer.List(it) } ?: FetchAnswer.Answered
                }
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
 * Either can be null. Duplicates are asked once.
 */
internal fun wellKnownLocations(serverName: String?, homeserverUrl: String?): List<HttpUrl> {
    val bases = buildList {
        serverName?.trim()?.takeIf { it.isNotEmpty() && '/' !in it && '@' !in it }?.let { add("https://$it") }
        homeserverUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
    }
    return bases.mapNotNull { base ->
        val url = base.toHttpUrlOrNull() ?: return@mapNotNull null
        url.newBuilder()
            .encodedPath("/")
            .query(null)
            .fragment(null)
            .addPathSegments(WELL_KNOWN_PATH)
            .build()
    }.distinct()
}

/** Reads the bridge list from the well-known file. Null when the file is not JSON or has no list. */
internal fun parseWellKnown(body: String): List<String>? {
    val root = try {
        Json.parseToJsonElement(body)
    } catch (e: IllegalArgumentException) {
        // kotlinx.serialization's SerializationException is an IllegalArgumentException.
        return null
    }
    val list = (root as? JsonObject)?.get(BRIDGES_KEY) as? JsonArray ?: return null
    return list.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
}

/**
 * Keeps only URLs that may receive the access token: https (or http when [allowCleartext]),
 * no user info, no fragment, no query. Trailing slashes are removed, duplicates dropped, at most [MAX_BRIDGES] kept.
 */
internal fun sanitizeBridgeUrls(entries: List<String>, allowCleartext: Boolean): List<String> {
    return entries.asSequence()
        .map { it.trim() }
        .filter { it.startsWith("https://", ignoreCase = true) || (allowCleartext && it.startsWith("http://", ignoreCase = true)) }
        .mapNotNull { it.toHttpUrlOrNull() }
        .filter { it.username.isEmpty() && it.password.isEmpty() && it.fragment == null && it.query == null }
        .map { it.toString().trimEnd('/') }
        .distinct()
        .take(MAX_BRIDGES)
        .toList()
}
