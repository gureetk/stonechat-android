/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.http

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Derives the HTTP client for bridge calls from the app's client.
 *
 * The app's client logs request and response headers and bodies at debug log level, and redacts nothing.
 * Bridge calls carry the Matrix access token, login names and cookies, so every interceptor except the
 * ones [keepInterceptor] accepts (the user-agent one) is removed, and no network interceptor is kept.
 */
internal fun deriveBridgeHttpClient(
    appClient: OkHttpClient,
    keepInterceptor: (Interceptor) -> Boolean,
    timeoutSeconds: Long = 15,
): OkHttpClient {
    return appClient.newBuilder()
        .apply {
            interceptors().retainAll(keepInterceptor)
            networkInterceptors().clear()
        }
        .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .callTimeout(timeoutSeconds * 2, TimeUnit.SECONDS)
        // Set explicitly, so nothing the app's client gains in a later Element release reaches bridge calls:
        // no redirects (the token must not follow one), no HTTP cache, no event listener, no cookies, no authenticator.
        .followRedirects(false)
        .followSslRedirects(false)
        .cache(null)
        .eventListener(EventListener.NONE)
        .cookieJar(CookieJar.NO_COOKIES)
        .authenticator(Authenticator.NONE)
        .build()
}

/**
 * The client for `display_and_wait` steps, which block until a person has acted on their phone.
 * Same as [bridgeClient], with a long read timeout.
 */
internal fun deriveWaitHttpClient(bridgeClient: OkHttpClient, waitSeconds: Long = 180): OkHttpClient {
    return bridgeClient.newBuilder()
        .readTimeout(waitSeconds, TimeUnit.SECONDS)
        .callTimeout(waitSeconds + 30, TimeUnit.SECONDS)
        .build()
}

/** An HTTP status and the answer's body, read in full. The body can hold login secrets, so its text form leaves it out. */
/** [retryAfter] is the `Retry-After` header, as sent (M7: the homeserver state client reads it on a 429). */
internal data class HttpAnswer(val code: Int, val body: String, val retryAfter: String? = null) {
    override fun toString() = "HttpAnswer(code=$code, body=<${body.length} chars>)"
}

/**
 * Runs the call and reads the whole body on OkHttp's own thread, never on the caller's: the caller may be
 * on the main thread (the session scope is). The call is cancelled when the coroutine is cancelled, also while
 * the body is being read. A body longer than [maxBytes] fails with an [AnswerTooLargeException].
 */
internal suspend fun Call.awaitAnswer(maxBytes: Long = MAX_ANSWER_BYTES): HttpAnswer = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            val answer = try {
                response.use { readAnswer(it, maxBytes) }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                continuation.resumeWithException(e as? IOException ?: IOException(e.javaClass.simpleName))
                return
            }
            continuation.resume(answer) { _, _, _ -> }
        }

        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }
    })
}

internal const val MAX_ANSWER_BYTES = 1024L * 1024L

/** The answer's body was longer than the caller's limit. Thrown by [awaitAnswer]. */
internal class AnswerTooLargeException(maxBytes: Long) : IOException("answer longer than $maxBytes bytes")

private fun readAnswer(response: Response, maxBytes: Long): HttpAnswer {
    val source = response.body.source()
    if (source.request(maxBytes + 1)) throw AnswerTooLargeException(maxBytes)
    return HttpAnswer(response.code, source.buffer.readUtf8(), response.header("Retry-After"))
}
