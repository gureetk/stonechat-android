/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import app.cash.turbine.Event
import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.privacy.api.AutoLock
import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import ca.gureet.stonechat.features.privacy.test.FakePrivacySettings
import com.google.common.truth.Truth.assertThat
import io.element.android.features.lockscreen.test.FakeLockScreenService
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

private suspend fun TurbineTestContext<PrivacyState>.awaitState(predicate: (PrivacyState) -> Boolean): PrivacyState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

private fun aParams(
    showSecureBackup: Boolean = true,
    accountManagementUrl: String? = null,
) = PrivacyEntryPoint.Params(
    showSecureBackup = showSecureBackup,
    showSecureBackupBadge = false,
    accountManagementUrl = accountManagementUrl,
)

/** A PIN check that the test answers: by default the PIN is entered as soon as it is asked for. */
private class PassingPinGate(private val passOnRequest: Boolean = true) : AutoLockPinGate {
    var requests = 0
    override val isPassed = MutableStateFlow(false)

    override fun requestPin() {
        requests++
        if (passOnRequest) isPassed.value = true
    }

    override fun consume() {
        isPassed.value = false
    }
}

class PrivacyPresenterTest {
    @Test
    fun `with no PIN the auto-lock row is hidden and hiding is on`() = runTest {
        val presenter = PrivacyPresenter(aParams(), PassingPinGate(), FakePrivacySettings(), FakeLockScreenService())
        presenter.test {
            val state = awaitItem()
            assertThat(state.isPinSet).isFalse()
            assertThat(state.showAutoLock).isFalse()
            assertThat(state.hideInRecents).isTrue()
            assertThat(state.autoLock).isEqualTo(AutoLock.Minutes2)
            assertThat(state.canManageAccount).isFalse()
            assertThat(state.showSecureBackup).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `with a PIN the auto-lock row shows the stored choice`() = runTest {
        val lockScreenService = FakeLockScreenService().apply { setIsPinSetup(true) }
        val presenter = PrivacyPresenter(aParams(), PassingPinGate(), FakePrivacySettings(autoLock = AutoLock.Minutes15), lockScreenService)
        presenter.test {
            val state = awaitState { it.isPinSet && it.autoLock == AutoLock.Minutes15 }
            assertThat(state.showAutoLock).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `choosing an auto-lock stores it and closes the dialog`() = runTest {
        val settings = FakePrivacySettings()
        val lockScreenService = FakeLockScreenService().apply { setIsPinSetup(true) }
        val presenter = PrivacyPresenter(aParams(), PassingPinGate(), settings, lockScreenService)
        presenter.test {
            awaitState { it.isPinSet }.eventSink(PrivacyEvent.OpenAutoLockDialog)
            awaitState { it.showAutoLockDialog }.eventSink(PrivacyEvent.SetAutoLock(AutoLock.Immediately))
            val state = awaitState { !it.showAutoLockDialog && it.autoLock == AutoLock.Immediately }
            assertThat(settings.autoLock.value).isEqualTo(AutoLock.Immediately)
            assertThat(state.showAutoLock).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the dialog never shows without a PIN`() = runTest {
        val presenter = PrivacyPresenter(aParams(), PassingPinGate(), FakePrivacySettings(), FakeLockScreenService())
        presenter.test {
            awaitItem().eventSink(PrivacyEvent.OpenAutoLockDialog)
            val later = cancelAndConsumeRemainingEvents().filterIsInstance<Event.Item<PrivacyState>>()
            later.forEach { assertThat(it.value.showAutoLockDialog).isFalse() }
        }
    }

    @Test
    fun `the hide switch is stored`() = runTest {
        val settings = FakePrivacySettings()
        val presenter = PrivacyPresenter(aParams(), PassingPinGate(), settings, FakeLockScreenService())
        presenter.test {
            awaitItem().eventSink(PrivacyEvent.SetHideInRecents(false))
            awaitState { !it.hideInRecents }
            assertThat(settings.hideInRecents.value).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the rows follow what Settings passed`() = runTest {
        val presenter = PrivacyPresenter(
            aParams(showSecureBackup = false, accountManagementUrl = "https://account.example.org"),
            PassingPinGate(),
            FakePrivacySettings(),
            FakeLockScreenService(),
        )
        presenter.test {
            val state = awaitItem()
            assertThat(state.showSecureBackup).isFalse()
            assertThat(state.canManageAccount).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `audit S3 - the auto-lock choice opens only after the PIN`() = runTest {
        val gate = PassingPinGate(passOnRequest = false)
        val lockScreenService = FakeLockScreenService().apply { setIsPinSetup(true) }
        val presenter = PrivacyPresenter(aParams(), gate, FakePrivacySettings(), lockScreenService)
        presenter.test {
            awaitState { it.isPinSet }.eventSink(PrivacyEvent.OpenAutoLockDialog)
            assertThat(gate.requests).isEqualTo(1)
            // The PIN is entered: the choice opens, and the pass is used up.
            gate.isPassed.value = true
            awaitState { it.showAutoLockDialog }
            assertThat(gate.isPassed.value).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `audit S4 - with a PIN, hiding in recent apps is on and cannot be switched off`() = runTest {
        val settings = FakePrivacySettings(hideInRecents = false)
        val lockScreenService = FakeLockScreenService().apply { setIsPinSetup(true) }
        val presenter = PrivacyPresenter(aParams(), PassingPinGate(), settings, lockScreenService)
        presenter.test {
            val state = awaitState { it.isPinSet }
            assertThat(state.hideInRecents).isTrue()
            assertThat(state.isHideInRecentsForced).isTrue()
            state.eventSink(PrivacyEvent.SetHideInRecents(false))
            cancelAndIgnoreRemainingEvents()
            assertThat(settings.hideInRecents.value).isFalse()
            assertThat(isHiddenInRecents(switchOn = false, isPinSet = true)).isTrue()
            assertThat(isHiddenInRecents(switchOn = false, isPinSet = false)).isFalse()
        }
    }
}
