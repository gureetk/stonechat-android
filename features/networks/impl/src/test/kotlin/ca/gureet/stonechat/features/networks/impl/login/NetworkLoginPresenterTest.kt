/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.DisplayType
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.di.FakeNetworksBackend
import ca.gureet.stonechat.features.networks.impl.login.web.CookieLoginCollector
import ca.gureet.stonechat.features.networks.impl.login.web.WebFeatures
import ca.gureet.stonechat.features.networks.impl.login.web.aCookieStep
import ca.gureet.stonechat.features.networks.impl.login.web.aField
import ca.gureet.stonechat.features.networks.impl.login.web.aSource
import ca.gureet.stonechat.features.networks.test.aNetwork
import ca.gureet.stonechat.features.networks.test.aNetworkLoginFlow
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val WHATSAPP = "https://bridges.example.org/whatsapp"

/** Skips states until one whose step matches. */
private suspend fun TurbineTestContext<NetworkLoginState>.awaitStep(predicate: (LoginScreenStep) -> Boolean): NetworkLoginState {
    while (true) {
        val state = awaitItem()
        if (predicate(state.step)) return state
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkLoginPresenterTest {
    private val oneFlow = aNetwork(bridgeUrl = WHATSAPP, logins = emptyList())
    private val twoFlows = aNetwork(
        bridgeUrl = WHATSAPP,
        logins = emptyList(),
        loginFlows = listOf(aNetworkLoginFlow(id = "qr"), aNetworkLoginFlow(id = "phone", name = "Pairing code")),
    )

    private fun TestScope.aPresenter(
        backend: FakeNetworksBackend,
        existingLoginId: String? = null,
        reconnectLost: Boolean = false,
    ) = LoginScreenPresenter(
        bridgeUrl = WHATSAPP,
        existingLoginId = existingLoginId,
        reconnectLost = reconnectLost,
        backend = backend,
        cleanupScope = backgroundScope,
    )

    @Test
    fun `with one way to sign in, the login starts by itself and shows the QR code`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep(data = "fake-qr"))
        aPresenter(backend).test {
            val state = awaitStep { it is LoginScreenStep.ShowQrCode }
            assertThat((state.step as LoginScreenStep.ShowQrCode).data).isEqualTo("fake-qr")
            assertThat(state.networkName).isEqualTo("WhatsApp")
            assertThat(state.canChooseAnotherFlow).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).containsExactly("qr" to null)
        assertThat(backend.refreshCount).isEqualTo(0)
    }

    @Test
    fun `M15 a cookie step shows the web sign-in, and Done sends the collected values`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        val step = aCookieStep(
            aField("username", aSource(CookieSourceType.COOKIE, "username")),
            aField("password", aSource(CookieSourceType.COOKIE, "password")),
            url = "https://login.example.org/start",
        )
        backend.loginApi.startResults += BridgeResult.Success(step)
        backend.loginApi.cookieSubmitResults += BridgeResult.Success(aCompleteStep())
        aPresenter(backend).test {
            val web = awaitStep { it is LoginScreenStep.WebLogin }
            val page = (web.step as LoginScreenStep.WebLogin).page
            assertThat(page.host).isEqualTo("login.example.org")
            assertThat(page.key).isEqualTo("process-1/cookies/txn")
            assertThat((web.step as LoginScreenStep.WebLogin).submitting).isFalse()
            assertThat(web.step.mayShowSecret()).isTrue()
            // The fake feed the web view gives in the app.
            val collector = CookieLoginCollector(page.step)
            collector.onCookies("https://login.example.org/home", "username=rig; password=pw")
            web.eventSink(NetworkLoginEvent.FinishWeb(collector.state.values))
            awaitStep { it == LoginScreenStep.Connected }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.cookieSubmitCalls.single().second).containsExactly("username", "rig", "password", "pw")
        assertThat(backend.requestRefreshCount).isEqualTo(1)
    }

    @Test
    fun `M15 a refused web sign-in shows why, and Try again starts again`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aCookieStep(aField("a", aSource(CookieSourceType.REQUEST_BODY, "a"))))
        backend.loginApi.startResults += BridgeResult.Success(
            aCookieStep(aField("a", aSource(CookieSourceType.COOKIE, "a")), url = "http://login.example.org/"),
        )
        aPresenter(backend).test {
            val refused = awaitStep { it is LoginScreenStep.WebRefused }
            assertThat(refused.step).isEqualTo(LoginScreenStep.WebRefused(WebRefusalReason.SOURCES_NOT_COLLECTABLE))
            assertThat(refused.step.mayShowSecret()).isFalse()
            refused.eventSink(NetworkLoginEvent.Retry)
            val blocked = awaitStep { it is LoginScreenStep.WebRefused && it.reason == WebRefusalReason.URL_BLOCKED }
            assertThat(blocked.step).isEqualTo(LoginScreenStep.WebRefused(WebRefusalReason.URL_BLOCKED))
            cancelAndIgnoreRemainingEvents()
        }
        runCurrent()
        assertThat(backend.loginApi.startCalls).hasSize(2)
        assertThat(backend.loginApi.cancelCalls).containsExactly("process-1", "process-1")
    }

    @Test
    fun `M15 Try again restarts a hidden web sign-in that gave up, but not a visible one`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        val field = aField("a", aSource(CookieSourceType.COOKIE, "a"))
        backend.loginApi.startResults += BridgeResult.Success(aCookieStep(field))
        backend.loginApi.startResults += BridgeResult.Success(aCookieStep(field, hidden = true, loginId = "process-2"))
        backend.loginApi.startResults += BridgeResult.Success(aCookieStep(field, hidden = true, loginId = "process-3"))
        aPresenter(backend).test {
            val visible = awaitStep { it is LoginScreenStep.WebLogin }
            assertThat((visible.step as LoginScreenStep.WebLogin).page.hidden).isFalse()
            // A visible page has no Try again: the event is ignored.
            visible.eventSink(NetworkLoginEvent.Retry)
            runCurrent()
            assertThat(backend.loginApi.startCalls).hasSize(1)
            // Another way in: leave and start again through the first-step restart the runner offers for failures.
            visible.eventSink(NetworkLoginEvent.ChooseAnotherFlow)
            val hidden = awaitStep { it is LoginScreenStep.WebLogin && it.page.hidden }
            hidden.eventSink(NetworkLoginEvent.Retry)
            val again = awaitStep { it is LoginScreenStep.WebLogin && it.page.key.startsWith("process-3/") }
            assertThat((again.step as LoginScreenStep.WebLogin).restartNote).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
        runCurrent()
        assertThat(backend.loginApi.startCalls).hasSize(3)
        assertThat(backend.loginApi.cancelCalls).containsAtLeast("process-1", "process-2")
    }

    @Test
    fun `M15 the screen reads the web view's features once and refuses what they cannot do`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aCookieStep(aField("a", aSource(CookieSourceType.LOCAL_STORAGE, "a"))))
        var reads = 0
        val presenter = LoginScreenPresenter(
            bridgeUrl = WHATSAPP,
            existingLoginId = null,
            reconnectLost = false,
            backend = backend,
            cleanupScope = backgroundScope,
            readWebFeatures = {
                reads++
                WebFeatures.NONE
            },
        )
        presenter.test {
            val refused = awaitStep { it is LoginScreenStep.WebRefused }
            assertThat(refused.step).isEqualTo(LoginScreenStep.WebRefused(WebRefusalReason.SOURCES_NOT_COLLECTABLE))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reads).isEqualTo(1)
    }

    @Test
    fun `sign in again passes the existing login`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        aPresenter(backend, existingLoginId = "login-1").test {
            awaitStep { it is LoginScreenStep.ShowQrCode }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).containsExactly("qr" to "login-1")
    }

    @Test
    fun `with several ways to sign in, the user chooses one`() = runTest {
        val backend = FakeNetworksBackend(listOf(twoFlows))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep(type = DisplayType.CODE, data = "1234"))
        aPresenter(backend).test {
            val choose = awaitStep { it == LoginScreenStep.ChooseFlow }
            assertThat(choose.flows.map { it.id }).containsExactly("qr", "phone").inOrder()
            assertThat(backend.loginApi.startCalls).isEmpty()
            // A flow the bridge does not offer is ignored.
            choose.eventSink(NetworkLoginEvent.ChooseFlow("cookies"))
            choose.eventSink(NetworkLoginEvent.ChooseFlow("phone"))
            val code = awaitStep { it is LoginScreenStep.ShowCode }
            assertThat(code.canChooseAnotherFlow).isTrue()
            code.eventSink(NetworkLoginEvent.ChooseAnotherFlow)
            awaitStep { it == LoginScreenStep.ChooseFlow }
            cancelAndIgnoreRemainingEvents()
        }
        runCurrent()
        assertThat(backend.loginApi.startCalls).containsExactly("phone" to null)
        // Going back to the choice ended the login on the bridge.
        assertThat(backend.loginApi.cancelCalls).containsExactly("process-1")
    }

    @Test
    fun `a completed login shows connected, asks the session to refresh once, and starts nothing more`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        backend.loginApi.waitResults += BridgeResult.Success(aCompleteStep())
        aPresenter(backend).test {
            awaitStep { it == LoginScreenStep.Connected }
            // The bridge's answer arrives in the registry: the network gets a login. No second login starts.
            backend.networks.value = listOf(oneFlow.copy(name = "WhatsApp (updated)"))
            val state = awaitStep { true }
            assertThat(state.step).isEqualTo(LoginScreenStep.Connected)
            cancelAndIgnoreRemainingEvents()
        }
        runCurrent()
        assertThat(backend.requestRefreshCount).isEqualTo(1)
        assertThat(backend.loginApi.startCalls).hasSize(1)
        assertThat(backend.loginApi.cancelCalls).isEmpty()
    }

    @Test
    fun `before discovery has listed the bridge, the screen refreshes first and shows starting`() = runTest {
        var listed = false
        val backend = FakeNetworksBackend(listOf(oneFlow), isListedResult = { listed })
        backend.refreshGate = CompletableDeferred()
        backend.onRefresh = { listed = true }
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        aPresenter(backend).test {
            assertThat(awaitItem().step).isEqualTo(LoginScreenStep.Starting)
            runCurrent()
            assertThat(backend.refreshCount).isEqualTo(1)
            // Nothing is sent to the bridge before discovery has listed it.
            assertThat(backend.loginApi.startCalls).isEmpty()
            backend.refreshGate?.complete(Unit)
            awaitStep { it is LoginScreenStep.ShowQrCode }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).containsExactly("qr" to null)
    }

    @Test
    fun `a bridge still not listed after the refresh shows cannot reach, and try again checks again`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow), isListedResult = { false })
        aPresenter(backend).test {
            val failed = awaitStep { it is LoginScreenStep.Failed }
            assertThat(failed.step).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH))
            failed.eventSink(NetworkLoginEvent.Retry)
            // The fake answers at once, so "starting" may never be drawn: check that it asked again.
            runCurrent()
            assertThat(backend.refreshCount).isEqualTo(2)
            assertThat(expectMostRecentItem().step).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH))
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).isEmpty()
    }

    @Test
    fun `sign in again restored after the app was stopped starts nothing`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow), isListedResult = { false })
        aPresenter(backend, reconnectLost = true).test {
            val state = awaitItem()
            assertThat(state.step).isEqualTo(LoginScreenStep.ReconnectLost)
            state.eventSink(NetworkLoginEvent.ChooseFlow("qr"))
            state.eventSink(NetworkLoginEvent.Retry)
            runCurrent()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).isEmpty()
        assertThat(backend.refreshCount).isEqualTo(0)
    }

    @Test
    fun `a refresh that empties the flows during a login keeps the QR code and the login`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        aPresenter(backend).test {
            awaitStep { it is LoginScreenStep.ShowQrCode }
            backend.networks.value = emptyList()
            val state = awaitStep { true }
            // This is the state after the refresh: the flows are gone, the QR code stays.
            assertThat(state.flows).isEmpty()
            assertThat(state.step).isInstanceOf(LoginScreenStep.ShowQrCode::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a network without a supported way to sign in says so, and starts nothing`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow.copy(loginFlows = listOf(aNetworkLoginFlow(isSupported = false)))))
        aPresenter(backend).test {
            awaitStep { it == LoginScreenStep.NoSupportedFlow }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).isEmpty()
    }

    @Test
    fun `leaving the screen during a login ends it on the bridge`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-7"))
        aPresenter(backend).test {
            awaitStep { it is LoginScreenStep.ShowQrCode }
            cancelAndIgnoreRemainingEvents()
        }
        runCurrent()
        assertThat(backend.loginApi.cancelCalls).containsExactly("process-7")
    }

    @Test
    fun `a failed login can be tried again`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Failure(BridgeError.Unreachable)
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        aPresenter(backend).test {
            val failed = awaitStep { it is LoginScreenStep.Failed }
            assertThat(failed.step).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH))
            failed.eventSink(NetworkLoginEvent.Retry)
            awaitStep { it is LoginScreenStep.ShowQrCode }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).hasSize(2)
    }

    @Test
    fun `a quick second choice does not stop the login the first one started`() = runTest {
        val backend = FakeNetworksBackend(listOf(twoFlows))
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        backend.loginApi.startGate = CompletableDeferred()
        aPresenter(backend).test {
            val choose = awaitStep { it == LoginScreenStep.ChooseFlow }
            // Two taps before the screen has redrawn.
            choose.eventSink(NetworkLoginEvent.ChooseFlow("qr"))
            choose.eventSink(NetworkLoginEvent.ChooseFlow("phone"))
            runCurrent()
            backend.loginApi.startGate?.complete(Unit)
            awaitStep { it is LoginScreenStep.ShowQrCode }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).containsExactly("qr" to null)
    }

    @Test
    fun `try again is taken once while the new login is starting`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        backend.loginApi.startResults += BridgeResult.Failure(BridgeError.Unreachable)
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        aPresenter(backend).test {
            val failed = awaitStep { it is LoginScreenStep.Failed }
            backend.loginApi.startGate = CompletableDeferred()
            failed.eventSink(NetworkLoginEvent.Retry)
            failed.eventSink(NetworkLoginEvent.Retry)
            runCurrent()
            backend.loginApi.startGate?.complete(Unit)
            awaitStep { it is LoginScreenStep.ShowQrCode }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.startCalls).hasSize(2)
    }

    @Test
    fun `a bridge that cannot be reached offers no other way to sign in`() = runTest {
        val backend = FakeNetworksBackend(listOf(twoFlows), isListedResult = { false })
        aPresenter(backend).test {
            val failed = awaitStep { it is LoginScreenStep.Failed }
            assertThat(failed.flows).hasSize(2)
            assertThat(failed.canChooseAnotherFlow).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a listed bridge whose answer is not known yet is refreshed first, without showing no way to sign in`() = runTest {
        val backend = FakeNetworksBackend(emptyList())
        backend.refreshGate = CompletableDeferred()
        backend.onRefresh = { backend.networks.value = listOf(oneFlow) }
        backend.loginApi.startResults += BridgeResult.Success(aDisplayStep())
        aPresenter(backend).test {
            assertThat(awaitItem().step).isEqualTo(LoginScreenStep.Starting)
            runCurrent()
            assertThat(backend.refreshCount).isEqualTo(1)
            backend.refreshGate?.complete(Unit)
            // Every state on the way is "starting" until the QR code: never "no way to sign in".
            val shown = awaitStep { it != LoginScreenStep.Starting }
            assertThat(shown.step).isInstanceOf(LoginScreenStep.ShowQrCode::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the steps that may show a secret mark the window secure from the start`() {
        assertThat(LoginScreenStep.Starting.mayShowSecret()).isTrue()
        assertThat(LoginScreenStep.ShowQrCode("fake", null).mayShowSecret()).isTrue()
        assertThat(LoginScreenStep.ShowCode("fake", null).mayShowSecret()).isTrue()
        assertThat(LoginScreenStep.Waiting(null).mayShowSecret()).isTrue()
        assertThat(LoginScreenStep.Connected.mayShowSecret()).isFalse()
        assertThat(LoginScreenStep.ChooseFlow.mayShowSecret()).isFalse()
        assertThat(LoginScreenStep.Failed(LoginFailureReason.EXPIRED).mayShowSecret()).isFalse()
        assertThat(LoginScreenStep.StepNotSupported().mayShowSecret()).isFalse()
    }

    @Test
    fun `M12 a form is shown, sent once on a double tap, and completes`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        val form = aFormStep(
            stepId = "login",
            fields = listOf(
                anInputField("username", InputFieldType.USERNAME),
                anInputField("password", InputFieldType.PASSWORD),
            ),
        )
        backend.loginApi.startResults += BridgeResult.Success(form)
        val gate = CompletableDeferred<Unit>()
        backend.loginApi.submitGate = gate
        backend.loginApi.submitResults += BridgeResult.Success(aCompleteStep())
        aPresenter(backend).test {
            val shown = awaitStep { it is LoginScreenStep.Form }
            val step = shown.step as LoginScreenStep.Form
            assertThat(step.fields.map { it.id }).containsExactly("username", "password").inOrder()
            assertThat(step.heading).isEqualTo(FormHeading.SIGN_IN)
            assertThat(step.submitting).isFalse()
            assertThat(shown.isReconnect).isFalse()
            val values = mapOf("username" to "name", "password" to "fake-password")
            shown.eventSink(NetworkLoginEvent.SubmitForm(values))
            shown.eventSink(NetworkLoginEvent.SubmitForm(values))
            val sending = awaitStep { it is LoginScreenStep.Form && it.submitting }
            assertThat(sending.step.mayShowSecret()).isTrue()
            gate.complete(Unit)
            awaitStep { it == LoginScreenStep.Connected }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.submitCalls).hasSize(1)
        assertThat(backend.requestRefreshCount).isEqualTo(1)
    }

    @Test
    fun `M12 a reconnect says so, and back goes one step`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        val code = aFormStep(stepId = "code", canCancel = true)
        backend.loginApi.startResults += BridgeResult.Success(code)
        backend.loginApi.cancelStepResults += BridgeResult.Success(aFormStep(stepId = "phone"))
        aPresenter(backend, existingLoginId = "login-1").test {
            val shown = awaitStep { it is LoginScreenStep.Form }
            assertThat(shown.isReconnect).isTrue()
            assertThat((shown.step as LoginScreenStep.Form).canGoBack).isTrue()
            shown.eventSink(NetworkLoginEvent.GoBackOneStep)
            val back = awaitStep { it is LoginScreenStep.Form && it.formKey.contains("/phone/") }
            assertThat((back.step as LoginScreenStep.Form).canGoBack).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.loginApi.cancelStepCalls).hasSize(1)
        assertThat(backend.loginApi.startCalls).containsExactly("qr" to "login-1")
    }

    @Test
    fun `M12 a wrong answer fails, and try again brings the form back with the username kept`() = runTest {
        val backend = FakeNetworksBackend(listOf(oneFlow))
        val form = aFormStep(
            stepId = "login",
            fields = listOf(
                anInputField("username", InputFieldType.USERNAME),
                anInputField("password", InputFieldType.PASSWORD),
            ),
        )
        backend.loginApi.startResults += BridgeResult.Success(form)
        backend.loginApi.submitResults += BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "Internal error in login step"))
        backend.loginApi.startResults += BridgeResult.Success(form.copy(loginId = "process-2"))
        aPresenter(backend).test {
            val shown = awaitStep { it is LoginScreenStep.Form }
            shown.eventSink(NetworkLoginEvent.SubmitForm(mapOf("username" to "rig-name", "password" to "incorrectpassword")))
            val failed = awaitStep { it is LoginScreenStep.Failed }
            assertThat(failed.step).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.BRIDGE_ERROR, "Internal error in login step"))
            failed.eventSink(NetworkLoginEvent.Retry)
            val again = awaitStep { it is LoginScreenStep.Form }.step as LoginScreenStep.Form
            assertThat(again.prefillNote).isTrue()
            assertThat(again.fields.associate { it.id to it.defaultValue }).containsExactly("username", "rig-name", "password", "")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the node's inputs keep the login ID out of their text form`() {
        val inputs = NetworkLoginNode.Inputs(bridgeUrl = WHATSAPP, existingLoginId = "+10000000000")
        assertThat(inputs.toString()).doesNotContain("+10000000000")
    }
}
