/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.impl.troubleshoot.DiagnosticPushHandler
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/**
 * M14: "Send test notification", as Element's PushLoopbackTest: ask the gateway for a test push and wait up to 10 seconds for
 * Element's diagnostic handler to see it arrive. It proves the gateway, the distributor and the app's receiver, not the
 * homeserver's own path to the gateway.
 */
@Inject
class PushTester(
    private val sessionId: SessionId,
    private val pushService: PushService,
    private val diagnosticPushHandler: DiagnosticPushHandler,
    private val clock: SystemClock,
) {
    suspend fun run(): PushTestResult = coroutineScope {
        val start = clock.epochMillis()
        // Listening starts before the push is asked for, so a fast push is not missed.
        val arrival = async(start = CoroutineStart.UNDISPATCHED) {
            diagnosticPushHandler.state.first()
            clock.epochMillis() - start
        }
        val sent = try {
            pushService.testPush(sessionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The class only: a gateway error message can hold a URL.
            Timber.w("Test push failed: ${e.javaClass.simpleName}")
            false
        }
        if (!sent) {
            arrival.cancel()
            return@coroutineScope PushTestResult.Failed
        }
        val millis = withTimeoutOrNull(TEST_TIMEOUT) { arrival.await() }
        if (millis == null) {
            arrival.cancel()
            PushTestResult.NothingArrived
        } else {
            PushTestResult.Arrived(millis)
        }
    }

    private companion object {
        val TEST_TIMEOUT = 10.seconds
    }
}
