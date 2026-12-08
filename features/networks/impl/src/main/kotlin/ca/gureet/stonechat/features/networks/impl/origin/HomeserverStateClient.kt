/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.client.AccessTokenProvider
import ca.gureet.stonechat.features.networks.impl.http.awaitAnswer
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.IOException

private const val TAG = "StonechatOrigins"

/** Largest state answer read for one room. A room with more state (thousands of members) is not asked about. */
internal const val MAX_STATE_ANSWER_BYTES = 2L * 1024L * 1024L

/** What a request for a room's bridge info gave. */
internal sealed interface StateAnswer {
    /** The room's state events of the two bridge info types, possibly none. */
    data class Events(val events: List<JsonObject>) : StateAnswer

    /** 403 or 404: the user cannot read the room's state (not joined, or the room is gone). */
    data object NotReadable : StateAnswer

    /** 429. Wait [retryAfterMs] (or a default) before the next request. */
    data class RateLimited(val retryAfterMs: Long?) : StateAnswer

    /** The answer was larger than [MAX_STATE_ANSWER_BYTES]. */
    data object TooLarge : StateAnswer

    /** Network error, timeout, 5xx, any other status or an answer that is not a JSON array. */
    data class Failed(val status: Int?) : StateAnswer

    /** Nothing was sent: no token, or a homeserver URL the client refuses. */
    data object NotSent : StateAnswer
}

/** Reads a room's bridge info. [HomeserverStateClient] in the app, a fake in tests. */
internal fun interface BridgeInfoReader {
    suspend fun bridgeInfoEvents(roomId: RoomId): StateAnswer
}

/**
 * Reads a room's state from the user's own homeserver: `GET /_matrix/client/v3/rooms/{roomId}/state`. Used only for
 * the rooms' bridge info, which the SDK's sliding sync does not ask for (M7 brief, decision 4).
 *
 * - The base URL is fixed to the session's homeserver ([homeserverUrl]); nothing else is ever called. This client is
 *   separate from the bridge client and from `DiscoveredBridges`.
 * - [httpClient] comes from `createBridgeHttpClient`: no logging interceptor, no redirects (the token never follows
 *   one), no cookies, no cache, 15 second timeouts.
 * - `https` only, unless [allowCleartext] (debug builds, for the test rig). A URL with user info, a query or a fragment
 *   is refused. The token is read for each call from [tokens], so a rotated token is used at once.
 * - The room ID is one encoded path segment. The answer is read up to [maxAnswerBytes]; over that, [StateAnswer.TooLarge].
 * - Only events of the two bridge info types are returned. Nothing about the room or the answer is logged except the
 *   status code.
 */
internal class HomeserverStateClient(
    homeserverUrl: String?,
    private val tokens: AccessTokenProvider,
    private val httpClient: OkHttpClient,
    private val allowCleartext: Boolean,
    private val maxAnswerBytes: Long = MAX_STATE_ANSWER_BYTES,
) : BridgeInfoReader {
    private val baseUrl: HttpUrl? = homeserverUrl?.toHttpUrlOrNull()?.takeIf { isAllowedBase(it, allowCleartext) }

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun bridgeInfoEvents(roomId: RoomId): StateAnswer {
        val base = baseUrl ?: return StateAnswer.NotSent
        val token = tokens.accessToken()?.takeIf { it.isNotEmpty() } ?: return StateAnswer.NotSent
        val url = base.newBuilder()
            .addPathSegments("_matrix/client/v3/rooms")
            .addPathSegment(roomId.value)
            .addPathSegment("state")
            .build()
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()
        val answer = try {
            httpClient.newCall(request).awaitAnswer(maxBytes = maxAnswerBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // awaitAnswer throws an IOException naming the limit when the answer is too long.
            return if (e.message?.startsWith("answer longer than") == true) StateAnswer.TooLarge else StateAnswer.Failed(status = null)
        }
        Timber.tag(TAG).d("room state: HTTP ${answer.code}")
        return when (answer.code) {
            200 -> parseEvents(answer.body)
            403, 404 -> StateAnswer.NotReadable
            429 -> StateAnswer.RateLimited(retryAfterMs(answer.body))
            else -> StateAnswer.Failed(status = answer.code)
        }
    }

    private fun parseEvents(body: String): StateAnswer {
        val array = try {
            json.parseToJsonElement(body) as? JsonArray
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            null
        } ?: return StateAnswer.Failed(status = 200)
        val events = array.mapNotNull { element ->
            (element as? JsonObject)?.takeIf {
                val type = (it["type"] as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
                type == BRIDGE_INFO_TYPE || type == LEGACY_BRIDGE_INFO_TYPE
            }
        }
        return StateAnswer.Events(events)
    }

    private fun retryAfterMs(body: String): Long? = try {
        ((json.parseToJsonElement(body) as? JsonObject)?.get("retry_after_ms") as? JsonPrimitive)?.longOrNull
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        null
    }
}

internal fun isAllowedBase(url: HttpUrl, allowCleartext: Boolean): Boolean {
    if (!url.isHttps && !allowCleartext) return false
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
    if (url.query != null || url.fragment != null) return false
    return true
}
