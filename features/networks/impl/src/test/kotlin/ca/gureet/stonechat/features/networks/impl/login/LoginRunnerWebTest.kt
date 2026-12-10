/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorKind
import ca.gureet.stonechat.features.networks.impl.login.web.CookieLoginCollector
import ca.gureet.stonechat.features.networks.impl.login.web.WebFeatures
import ca.gureet.stonechat.features.networks.impl.login.web.aCookieStep
import ca.gureet.stonechat.features.networks.impl.login.web.aField
import ca.gureet.stonechat.features.networks.impl.login.web.aSource
import ca.gureet.stonechat.features.networks.impl.login.web.checkCookieStep
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val BRIDGE = "https://bridges.example.org/meta"

private val webStep = aCookieStep(
    aField("username", aSource(CookieSourceType.COOKIE, "username", cookieDomain = "example.org")),
    aField("password", aSource(CookieSourceType.COOKIE, "password", cookieDomain = "example.org")),
    aField("extra", aSource(CookieSourceType.LOCAL_STORAGE, "extra"), required = false),
)

/** M15: the runner's web sign-in step. */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginRunnerWebTest {
    private val api = FakeBridgeLoginApi()
    private var completedCount = 0

    private fun TestScope.aScope() = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())

    private fun TestScope.aRunner(features: WebFeatures = WebFeatures.ALL, isDebug: Boolean = false) = LoginRunner(
        api = api,
        bridgeUrl = BRIDGE,
        scope = aScope(),
        cleanupScope = aScope(),
        clock = { testScheduler.currentTime },
        onCompleted = { completedCount++ },
        webCheck = { checkCookieStep(it, features, isDebug) },
    )

    private val LoginRunner.web get() = state.value as LoginProgress.NeedsWeb

    @Test
    fun `a cookie step reaches NeedsWeb and its values complete the login`() = runTest {
        api.startResults += BridgeResult.Success(webStep)
        api.cookieSubmitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        assertThat(runner.web.step).isEqualTo(webStep)
        assertThat(runner.web.submitting).isFalse()
        assertThat(runner.submitWeb(mapOf("username" to "u", "password" to "p", "unknown" to "x", "extra" to ""))).isTrue()
        assertThat(runner.web.submitting).isTrue()
        // A second Done (or the automatic submit racing it) is not taken.
        assertThat(runner.submitWeb(mapOf("username" to "u", "password" to "p"))).isFalse()
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        assertThat(completedCount).isEqualTo(1)
        // Only the step's field IDs, no empty values.
        assertThat(api.cookieSubmitCalls.single().second).containsExactly("username", "u", "password", "p").inOrder()
        advanceUntilIdle()
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `a submit missing a required field, or with nothing, is refused`() = runTest {
        api.startResults += BridgeResult.Success(webStep)
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        assertThat(runner.submitWeb(mapOf("username" to "u"))).isFalse()
        assertThat(runner.submitWeb(emptyMap())).isFalse()
        assertThat(runner.web.submitting).isFalse()
        assertThat(api.cookieSubmitCalls).isEmpty()
        assertThat(cleanWebValues(aCookieStep(aField("o", aSource(CookieSourceType.COOKIE, "o"), required = false)), emptyMap())).isNull()
    }

    @Test
    fun `values over the size cap are not sent (nit 17)`() {
        val step = aCookieStep(
            aField("r", aSource(CookieSourceType.COOKIE, "r")),
            aField("o", aSource(CookieSourceType.COOKIE, "o"), required = false),
        )
        val tooLong = "x".repeat(CookieLoginCollector.MAX_VALUE_LENGTH + 1)
        assertThat(cleanWebValues(step, mapOf("r" to "ok", "o" to tooLong))).containsExactly("r", "ok")
        assertThat(cleanWebValues(step, mapOf("r" to tooLong, "o" to "ok"))).isNull()
        val atCap = "x".repeat(CookieLoginCollector.MAX_VALUE_LENGTH)
        assertThat(cleanWebValues(step, mapOf("r" to atCap))).containsExactly("r", atCap)
    }

    @Test
    fun `the submit returns the next step, which is shown`() = runTest {
        val next = aCookieStep(aField("code", aSource(CookieSourceType.COOKIE, "code")), url = "https://checkpoint.example.org/")
        api.startResults += BridgeResult.Success(webStep)
        api.cookieSubmitResults += BridgeResult.Success(next.copy(stepId = "checkpoint"))
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        runner.submitWeb(mapOf("username" to "u", "password" to "p"))
        runCurrent()
        assertThat(runner.web.step.stepId).isEqualTo("checkpoint")
        assertThat(runner.web.submitting).isFalse()
    }

    @Test
    fun `a failed submit ends the process and Try again starts from the first step`() = runTest {
        api.startResults += BridgeResult.Success(webStep)
        api.cookieSubmitResults += BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "incorrect password", LoginErrorKind.USER_INPUT))
        api.startResults += BridgeResult.Success(webStep.copy(loginId = "process-2"))
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        runner.submitWeb(mapOf("username" to "u", "password" to "incorrectpassword"))
        runCurrent()
        val failed = runner.state.value as LoginProgress.Failed
        assertThat(failed.reason).isEqualTo(LoginFailure.Bridge("incorrect password", LoginErrorKind.USER_INPUT))
        advanceUntilIdle()
        assertThat(api.cancelCalls).containsExactly("process-1")
        runner.retry()
        runCurrent()
        assertThat(runner.web.step.loginId).isEqualTo("process-2")
        assertThat(runner.web.restarted).isTrue()
    }

    @Test
    fun `a submit that gets no answer is repeated with the same step, then fails as lost`() = runTest {
        api.startResults += BridgeResult.Success(webStep)
        repeat(4) { api.cookieSubmitResults += BridgeResult.Failure(BridgeError.TimedOut) }
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        runner.submitWeb(mapOf("username" to "u", "password" to "p"))
        advanceTimeBy(10_000)
        runCurrent()
        assertThat(api.cookieSubmitCalls).hasSize(4)
        assertThat(api.cookieSubmitCalls.map { it.first }.distinct()).containsExactly(webStep)
        assertThat((runner.state.value as LoginProgress.Failed).reason).isEqualTo(LoginFailure.AnswerLost)
    }

    @Test
    fun `leaving the screen ends the process`() = runTest {
        api.startResults += BridgeResult.Success(webStep)
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        runner.abandon()
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Idle)
        assertThat(api.cancelCalls).containsExactly("process-1")
        assertThat(runner.submitWeb(mapOf("username" to "u", "password" to "p"))).isFalse()
    }

    @Test
    fun `a step Stonechat will not run is refused and its process ended`() = runTest {
        api.startResults += BridgeResult.Success(aCookieStep())
        api.startResults += BridgeResult.Success(webStep.copy(url = "http://login.example.org/"))
        api.startResults += BridgeResult.Success(aCookieStep(aField("a", aSource(CookieSourceType.REQUEST_BODY, "a")), loginId = "p3"))
        api.startResults += BridgeResult.Success(webStep.copy(extractJs = "1", jsRequired = true, loginId = "p4"))
        val runner = aRunner(features = WebFeatures.NONE)
        val expected = listOf(
            WebRefusalReason.NO_FIELDS,
            WebRefusalReason.URL_BLOCKED,
            WebRefusalReason.SOURCES_NOT_COLLECTABLE,
            WebRefusalReason.JS_REQUIRED_UNSUPPORTED,
        )
        for (reason in expected) {
            runner.start("cookies", null)
            runCurrent()
            assertThat(runner.state.value).isEqualTo(LoginProgress.WebRefused(reason))
        }
        advanceUntilIdle()
        assertThat(api.cancelCalls).containsExactly("process-1", "process-1", "p3", "p4").inOrder()
    }

    @Test
    fun `the rig's http page is allowed in debug builds only`() = runTest {
        val rig = webStep.copy(url = "http://localhost:29330/pages/cookies.html")
        api.startResults += BridgeResult.Success(rig)
        val debugRunner = aRunner(isDebug = true)
        debugRunner.start("cookies", null)
        runCurrent()
        assertThat(debugRunner.state.value).isInstanceOf(LoginProgress.NeedsWeb::class.java)
        api.startResults += BridgeResult.Success(rig)
        val releaseRunner = aRunner(isDebug = false)
        releaseRunner.start("cookies", null)
        runCurrent()
        assertThat(releaseRunner.state.value).isEqualTo(LoginProgress.WebRefused(WebRefusalReason.URL_BLOCKED))
    }

    @Test
    fun `the step's text form carries no values`() {
        val withSecrets = webStep.copy(extractJs = "return document.cookie", initJs = "secret-script")
        assertThat(withSecrets.toString()).doesNotContain("document.cookie")
        assertThat(withSecrets.toString()).doesNotContain("secret-script")
        assertThat(LoginProgress.NeedsWeb(withSecrets).toString()).doesNotContain("secret-script")
    }

    @Test
    fun `M15 audit a retry starts the new process only after the bridge has ended the old one`() = runTest {
        api.startResults += BridgeResult.Success(webStep.copy(hidden = true))
        api.startResults += BridgeResult.Success(webStep.copy(hidden = true, loginId = "process-2"))
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        assertThat(runner.state.value).isInstanceOf(LoginProgress.NeedsWeb::class.java)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        api.cancelGate = gate
        runner.retry()
        runCurrent()
        assertThat(api.cancelCalls).containsExactly("process-1")
        assertThat(api.startCalls).hasSize(1)
        gate.complete(Unit)
        runCurrent()
        assertThat(api.startCalls).hasSize(2)
        assertThat((runner.state.value as LoginProgress.NeedsWeb).step.loginId).isEqualTo("process-2")
    }

    @Test
    fun `M15 audit a bridge that never ends the old process delays the retry by five seconds at most`() = runTest {
        api.startResults += BridgeResult.Success(webStep)
        api.startResults += BridgeResult.Success(webStep.copy(loginId = "process-2"))
        val runner = aRunner()
        runner.start("cookies", null)
        runCurrent()
        api.cancelGate = kotlinx.coroutines.CompletableDeferred()
        runner.retry()
        advanceTimeBy(4_000)
        runCurrent()
        assertThat(api.startCalls).hasSize(1)
        advanceTimeBy(1_500)
        runCurrent()
        assertThat(api.startCalls).hasSize(2)
    }
}
