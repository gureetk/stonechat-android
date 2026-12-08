/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.client.AccessTokenProvider
import ca.gureet.stonechat.features.networks.impl.discovery.isUnsafePathSegment
import ca.gureet.stonechat.features.networks.impl.http.AnswerTooLargeException
import ca.gureet.stonechat.features.networks.impl.http.HttpAnswer
import ca.gureet.stonechat.features.networks.impl.http.awaitAnswer
import io.element.android.libraries.matrix.api.core.MatrixPatterns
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

    /** Nothing was sent: no usable token, or a homeserver URL the client refuses. Stops the requests for this run. */
    data object NotSent : StateAnswer

    /** Nothing was sent for this room: its ID is not a room ID that can go into the URL. Other rooms are not affected. */
    data object Refused : StateAnswer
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
 *   is refused. The token is read for each call from [tokens], so a rotated token is used at once; after a 401
 *   `M_UNKNOWN_TOKEN` it is read again and the call made once more. A blank token, or one that cannot be read or is not
 *   a valid header value, sends nothing ([StateAnswer.NotSent]) and is never logged.
 * - The room ID must be a valid room ID (checked here, because `RoomId` checks only in debug builds) and not a dot
 *   segment; it is one encoded path segment. The answer is read up to [maxAnswerBytes]; over that, [StateAnswer.TooLarge].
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
        if (!MatrixPatterns.isRoomId(roomId.value) || isUnsafePathSegment(roomId.value)) return StateAnswer.Refused
        val url = base.newBuilder()
            .addPathSegments("_matrix/client/v3/rooms")
            .addPathSegment(roomId.value)
            .addPathSegment("state")
            .build()
        var retriedToken = false
        while (true) {
            val request = try {
                val token = tokens.accessToken()
                if (token.isNullOrBlank()) return StateAnswer.NotSent
                Request.Builder()
                    .url(url)
                    .get()
                    .header("Authorization", "Bearer $token")
                    .header("Accept", "application/json")
                    .build()
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // A token that cannot be read, or that is not a valid header value. Never log the token or the message.
                Timber.tag(TAG).w("room state: no usable token (${e.javaClass.simpleName})")
                return StateAnswer.NotSent
            }
            val answer = try {
                httpClient.newCall(request).awaitAnswer(maxBytes = maxAnswerBytes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AnswerTooLargeException) {
                return StateAnswer.TooLarge
            } catch (e: IOException) {
                return StateAnswer.Failed(status = null)
            }
            Timber.tag(TAG).d("room state: HTTP ${answer.code}")
            if (answer.code == 401 && !retriedToken && errcode(answer.body) == "M_UNKNOWN_TOKEN") {
                // The token may have rotated since it was read. Read it again and try once more.
                retriedToken = true
                continue
            }
            return when (answer.code) {
                200 -> parseEvents(answer.body)
                403, 404 -> StateAnswer.NotReadable
                429 -> StateAnswer.RateLimited(retryAfterMs(answer))
                else -> StateAnswer.Failed(status = answer.code)
            }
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

    private fun errcode(body: String): String? = try {
        ((json.parseToJsonElement(body) as? JsonObject)?.get("errcode") as? JsonPrimitive)?.takeIf { it.isString }?.content
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        null
    }

    /**
     * The wait a 429 asks for: the `Retry-After` header in seconds (Matrix 1.10 prefers it, and a rate limiting proxy
     * sends only that), else the body's older `retry_after_ms`. An HTTP date in the header is not read.
     */
    private fun retryAfterMs(answer: HttpAnswer): Long? {
        answer.retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.let { return it.coerceAtMost(MAX_RETRY_AFTER_SECONDS) * 1_000 }
        return try {
            ((json.parseToJsonElement(answer.body) as? JsonObject)?.get("retry_after_ms") as? JsonPrimitive)?.longOrNull
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            null
        }
    }
}

/** A `Retry-After` larger than a day is read as a day (the caller caps the wait much lower anyway). */
private const val MAX_RETRY_AFTER_SECONDS = 86_400L

internal fun isAllowedBase(url: HttpUrl, allowCleartext: Boolean): Boolean {
    if (!url.isHttps && !allowCleartext) return false
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
    if (url.query != null || url.fragment != null) return false
    return true
}
