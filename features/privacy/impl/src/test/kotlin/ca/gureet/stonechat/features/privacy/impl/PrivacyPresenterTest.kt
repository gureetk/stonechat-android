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

class PrivacyPresenterTest {
    @Test
    fun `with no PIN the auto-lock row is hidden and hiding is on`() = runTest {
        val presenter = PrivacyPresenter(aParams(), FakePrivacySettings(), FakeLockScreenService())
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
        val presenter = PrivacyPresenter(aParams(), FakePrivacySettings(autoLock = AutoLock.Minutes15), lockScreenService)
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
        val presenter = PrivacyPresenter(aParams(), settings, lockScreenService)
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
        val presenter = PrivacyPresenter(aParams(), FakePrivacySettings(), FakeLockScreenService())
        presenter.test {
            awaitItem().eventSink(PrivacyEvent.OpenAutoLockDialog)
            val later = cancelAndConsumeRemainingEvents().filterIsInstance<Event.Item<PrivacyState>>()
            later.forEach { assertThat(it.value.showAutoLockDialog).isFalse() }
        }
    }

    @Test
    fun `the hide switch is stored`() = runTest {
        val settings = FakePrivacySettings()
        val presenter = PrivacyPresenter(aParams(), settings, FakeLockScreenService())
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
}
