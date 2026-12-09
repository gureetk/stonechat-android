/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.DisplayType
import ca.gureet.stonechat.features.networks.impl.client.InputField
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorKind
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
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
import timber.log.Timber

private const val BRIDGE = "https://bridges.example.org/telegram"
private const val PHONE = "+10000000000"

internal fun anInputField(
    id: String,
    type: InputFieldType,
    optional: Boolean = false,
    defaultValue: String? = null,
) = InputField(
    type = type,
    rawType = type.name.lowercase(),
    id = id,
    name = LocalizedText(id),
    description = null,
    placeholder = null,
    defaultValue = defaultValue,
    optional = optional,
    pattern = null,
    minLength = null,
    maxLength = null,
    options = emptyList(),
)

internal fun aFormStep(
    stepId: String = "phone",
    txnId: String? = "txn-$stepId",
    fields: List<InputField> = listOf(anInputField("phone", InputFieldType.PHONE_NUMBER)),
    canCancel: Boolean = false,
    loginId: String = "process-1",
    instructions: String? = null,
) = LoginStep.UserInput(
    loginId = loginId,
    stepId = stepId,
    txnId = txnId,
    instructions = instructions?.let { LocalizedText(it) },
    fields = fields,
    canCancel = canCancel,
)

private val phoneStep = aFormStep()
private val codeStep = aFormStep(stepId = "code", fields = listOf(anInputField("code", InputFieldType.TWO_FACTOR_CODE)), canCancel = true)
private val passwordStep = aFormStep(stepId = "password", fields = listOf(anInputField("password", InputFieldType.PASSWORD)))

@OptIn(ExperimentalCoroutinesApi::class)
class LoginRunnerFormTest {
    private val api = FakeBridgeLoginApi()
    private var completedCount = 0

    private fun TestScope.aScope() = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())

    private fun TestScope.aRunner() = LoginRunner(
        api = api,
        bridgeUrl = BRIDGE,
        scope = aScope(),
        cleanupScope = aScope(),
        clock = { testScheduler.currentTime },
        onCompleted = { completedCount++ },
    )

    private val LoginRunner.input get() = state.value as LoginProgress.NeedsInput

    @Test
    fun `phone, code and two-step password chain to complete`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Success(codeStep)
        api.submitResults += BridgeResult.Success(passwordStep)
        api.submitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        assertThat(runner.input.step).isEqualTo(phoneStep)
        assertThat(runner.input.restarted).isFalse()
        assertThat(runner.submit(mapOf("phone" to PHONE))).isTrue()
        assertThat(runner.input.submitting).isTrue()
        runCurrent()
        assertThat(runner.input.step).isEqualTo(codeStep)
        assertThat(runner.input.submitting).isFalse()
        runner.submit(mapOf("code" to "12345"))
        runCurrent()
        assertThat(runner.input.step).isEqualTo(passwordStep)
        runner.submit(mapOf("password" to "fake-password"))
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        assertThat(completedCount).isEqualTo(1)
        assertThat(api.submitCalls.map { it.first.stepId to it.second }).containsExactly(
            "phone" to mapOf("phone" to PHONE),
            "code" to mapOf("code" to "12345"),
            "password" to mapOf("password" to "fake-password"),
        ).inOrder()
        advanceUntilIdle()
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `a pairing code shown after a form is waited for, as WhatsApp does`() = runTest {
        val pairing = aDisplayStep(stepId = "pairing", data = "ABCD-EFGH", type = DisplayType.CODE)
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Success(pairing)
        api.waitResults += BridgeResult.Success(aCompleteStep())
        val gate = CompletableDeferred<Unit>()
        api.waitGate = gate
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Waiting(pairing))
        gate.complete(Unit)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        assertThat(api.waitCalls).containsExactly(pairing)
    }

    @Test
    fun `a form that comes back is shown again with the bridge's words, and is not an error`() = runTest {
        val again = phoneStep.copy(txnId = "txn-phone-2", instructions = LocalizedText("That number is not valid"))
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Success(again)
        api.submitResults += BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "boom"))
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to "123"))
        runCurrent()
        assertThat(runner.input.step).isEqualTo(again)
        assertThat(runner.input.step.instructions?.text).isEqualTo("That number is not valid")
        // The number typed is offered again in the repeated form.
        assertThat(runner.input.prefill).containsExactly("phone", "123")
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        // Still the first step: "Try again" does not go back any further.
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Bridge("boom"), afterFirstStep = false))
    }

    @Test
    fun `a fatal error is reported with the bridge's kind, and ends the process`() = runTest {
        for (kind in LoginErrorKind.entries) {
            api.startResults += BridgeResult.Success(phoneStep)
            api.submitResults += BridgeResult.Failure(BridgeError.ServerError(400, "M_UNKNOWN", "fake-bridge-text", kind))
            val runner = aRunner()
            runner.start("phone", null)
            runCurrent()
            runner.submit(mapOf("phone" to PHONE))
            advanceUntilIdle()
            assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Bridge("fake-bridge-text", kind)))
        }
        assertThat(api.cancelCalls).hasSize(LoginErrorKind.entries.size)
    }

    @Test
    fun `a submit that times out is repeated with the same step and values, then succeeds`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Failure(BridgeError.TimedOut)
        api.submitResults += BridgeResult.Failure(BridgeError.Unreachable)
        api.submitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        assertThat(api.submitCalls).hasSize(1)
        advanceTimeBy(999)
        assertThat(api.submitCalls).hasSize(1)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        assertThat(api.submitCalls).hasSize(3)
        // The same step, so the same txn_id: the bridge answers a repeat with its earlier result.
        assertThat(api.submitCalls.map { it.first.txnId }.distinct()).containsExactly("txn-phone")
        assertThat(api.submitCalls.map { it.second }.distinct()).containsExactly(mapOf("phone" to PHONE))
        assertThat(testScheduler.currentTime).isAtLeast(3_000)
    }

    @Test
    fun `three unanswered repeats end as answer lost, and end the process`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        repeat(4) { api.submitResults += BridgeResult.Failure(BridgeError.TimedOut) }
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        advanceUntilIdle()
        assertThat(api.submitCalls).hasSize(4)
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.AnswerLost))
        assertThat(api.cancelCalls).containsExactly("process-1")
    }

    @Test
    fun `leaving while a submit is in flight ends the process once`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitGate = CompletableDeferred()
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        assertThat(api.submitCalls).hasSize(1)
        runner.abandon()
        runner.abandon()
        advanceUntilIdle()
        assertThat(api.cancelCalls).containsExactly("process-1")
        assertThat(runner.state.value).isEqualTo(LoginProgress.Idle)
    }

    @Test
    fun `a double tap sends once`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        assertThat(runner.submit(mapOf("phone" to PHONE))).isTrue()
        assertThat(runner.submit(mapOf("phone" to PHONE))).isFalse()
        assertThat(runner.goBack()).isFalse()
        runCurrent()
        assertThat(runner.submit(mapOf("phone" to PHONE))).isFalse()
        assertThat(api.submitCalls).hasSize(1)
    }

    @Test
    fun `back returns the step the bridge answers, with the answer kept`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Success(codeStep)
        val phoneAgain = phoneStep.copy(txnId = "txn-phone-2")
        api.cancelStepResults += BridgeResult.Success(phoneAgain)
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        // The phone step cannot go back.
        assertThat(runner.goBack()).isFalse()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        assertThat(runner.goBack()).isTrue()
        assertThat(runner.input.submitting).isTrue()
        runCurrent()
        assertThat(api.cancelStepCalls).containsExactly(codeStep)
        assertThat(runner.input.step).isEqualTo(phoneAgain)
        assertThat(runner.input.prefill).containsExactly("phone", PHONE)
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `a refused back ends the login like any other error`() = runTest {
        api.startResults += BridgeResult.Success(codeStep)
        api.cancelStepResults += BridgeResult.Failure(BridgeError.BadStep("M_BAD_STATE", "Login step cannot be cancelled"))
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.goBack()
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Bridge("Login step cannot be cancelled")))
        assertThat(api.cancelCalls).containsExactly("process-1")
    }

    @Test
    fun `unknown IDs are dropped, an empty optional field is left out, and a missing required one refuses the submit`() = runTest {
        val step = aFormStep(
            fields = listOf(
                anInputField("username", InputFieldType.USERNAME),
                anInputField("email", InputFieldType.EMAIL, optional = true),
                anInputField("password", InputFieldType.PASSWORD),
            ),
        )
        api.startResults += BridgeResult.Success(step)
        val runner = aRunner()
        runner.start("password", null)
        runCurrent()
        assertThat(runner.submit(mapOf("username" to "name"))).isFalse()
        assertThat(runner.submit(mapOf("username" to "name", "password" to ""))).isFalse()
        assertThat(runner.input.submitting).isFalse()
        assertThat(runner.submit(mapOf("username" to "name", "email" to "", "password" to "fake-password", "extra" to "x"))).isTrue()
        runCurrent()
        assertThat(api.submitCalls.single().second).containsExactly("username", "name", "password", "fake-password").inOrder()
    }

    @Test
    fun `try again starts afresh with the phone number kept and the code and password dropped`() = runTest {
        val loginForm = aFormStep(
            stepId = "login",
            fields = listOf(anInputField("username", InputFieldType.USERNAME), anInputField("password", InputFieldType.PASSWORD)),
        )
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Success(codeStep)
        api.submitResults += BridgeResult.Failure(BridgeError.ServerError(400, "M_UNKNOWN", "Invalid code", LoginErrorKind.USER_INPUT))
        api.startResults += BridgeResult.Success(phoneStep.copy(loginId = "process-2"))
        api.submitResults += BridgeResult.Success(codeStep.copy(loginId = "process-2"))
        api.submitResults += BridgeResult.Success(loginForm.copy(loginId = "process-2"))
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        runner.submit(mapOf("code" to "11111"))
        runCurrent()
        assertThat(runner.state.value).isEqualTo(
            LoginProgress.Failed(LoginFailure.Bridge("Invalid code", LoginErrorKind.USER_INPUT), afterFirstStep = true)
        )
        runner.retry()
        runCurrent()
        assertThat(api.startCalls).hasSize(2)
        assertThat(runner.input.step.loginId).isEqualTo("process-2")
        assertThat(runner.input.prefill).containsExactly("phone", PHONE)
        assertThat(runner.input.restarted).isTrue()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        // The code is a secret: never offered again. Only the first step says "from the start".
        assertThat(runner.input.prefill).isEmpty()
        assertThat(runner.input.restarted).isFalse()
        runner.submit(mapOf("code" to "22222"))
        runCurrent()
        assertThat(runner.input.step.stepId).isEqualTo("login")
        assertThat(runner.input.prefill).isEmpty()
    }

    @Test
    fun `a new start and leaving forget the kept answers`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "boom"))
        api.startResults += BridgeResult.Success(phoneStep)
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        runner.start("phone", null)
        runCurrent()
        assertThat(runner.input.prefill).isEmpty()
        assertThat(runner.input.restarted).isFalse()

        api.submitResults += BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "boom"))
        api.startResults += BridgeResult.Success(phoneStep)
        runner.submit(mapOf("phone" to PHONE))
        runCurrent()
        runner.abandon()
        // retry() after abandon() restarts the last flow, with nothing kept.
        runner.retry()
        runCurrent()
        assertThat(runner.input.prefill).isEmpty()
    }

    @Test
    fun `a submit answered with not found is expired, and nothing is left to end`() = runTest {
        api.startResults += BridgeResult.Success(phoneStep)
        api.submitResults += BridgeResult.Failure(BridgeError.NotFound("Login not found", LoginErrorKind.ABANDONED))
        val runner = aRunner()
        runner.start("phone", null)
        runCurrent()
        runner.submit(mapOf("phone" to PHONE))
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Expired))
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `no typed value, phone number or default reaches the log or a text form`() = runTest {
        val lines = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                lines += message
            }
        }
        Timber.plant(tree)
        try {
            val withDefault = aFormStep(fields = listOf(anInputField("phone", InputFieldType.PHONE_NUMBER, defaultValue = "+19999999999")))
            api.startResults += BridgeResult.Success(withDefault)
            api.submitResults += BridgeResult.Failure(BridgeError.TimedOut)
            api.submitResults += BridgeResult.Success(passwordStep)
            api.submitResults += BridgeResult.Failure(BridgeError.ServerError(400, "M_UNKNOWN", "fake-secret-message", LoginErrorKind.USER_INPUT))
            val runner = aRunner()
            runner.start("phone", null)
            runCurrent()
            runner.submit(mapOf("phone" to PHONE))
            advanceUntilIdle()
            runner.submit(mapOf("password" to "fake-secret-password"))
            advanceUntilIdle()
            runner.retry()
            api.startResults += BridgeResult.Success(withDefault)
            advanceUntilIdle()
            // The text forms a log line could use.
            Timber.tag("test").d("progress ${runner.state.value}, step $withDefault, field ${withDefault.fields.single()}")
            Timber.tag("test").d("event ${NetworkLoginEvent.SubmitForm(mapOf("phone" to PHONE))}")
        } finally {
            Timber.uproot(tree)
        }
        assertThat(lines).isNotEmpty()
        for (line in lines) {
            assertThat(line).doesNotContain(PHONE)
            assertThat(line).doesNotContain("+19999999999")
            assertThat(line).doesNotContain("fake-secret")
        }
    }
}
