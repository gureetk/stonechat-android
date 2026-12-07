/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.http

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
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
        .followRedirects(false)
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

/** Runs the call, cancelling it when the coroutine is cancelled. */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { _, value, _ -> value.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }
    })
}
