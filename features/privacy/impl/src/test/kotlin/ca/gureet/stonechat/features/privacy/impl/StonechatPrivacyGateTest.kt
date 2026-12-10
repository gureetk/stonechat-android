/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import ca.gureet.stonechat.features.privacy.api.AutoLock
import ca.gureet.stonechat.features.privacy.api.AutoLockTimer
import ca.gureet.stonechat.features.privacy.test.FakeAutoLockClock
import ca.gureet.stonechat.features.privacy.test.FakePrivacySettings
import com.google.common.truth.Truth.assertThat
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.test.FakeLockScreenService
import org.junit.Test

class StonechatPrivacyGateTest {
    private var now = 1_000L
    private val autoLock = AutoLockTimer(FakePrivacySettings(autoLock = AutoLock.DEFAULT), FakeAutoLockClock())
    private val lockScreenService = FakeLockScreenService().apply { setLockState(LockScreenLockState.Unlocked) }
    private val gate = StonechatPrivacyGate(autoLock, lockScreenService, startedAtMillis = 1_000L, nowMillis = { now })

    @Test
    fun `the splash stays until the start-up lock is decided`() {
        assertThat(gate.keepSplashOnScreen()).isTrue()
        autoLock.onStartupLockDecided()
        assertThat(gate.keepSplashOnScreen()).isFalse()
    }

    @Test
    fun `the splash stays while the app is locked`() {
        autoLock.onStartupLockDecided()
        lockScreenService.setLockState(LockScreenLockState.Locked)
        assertThat(gate.keepSplashOnScreen()).isTrue()
        now += 60_000L
        assertThat(gate.keepSplashOnScreen()).isTrue()
        lockScreenService.setLockState(LockScreenLockState.Unlocked)
        assertThat(gate.keepSplashOnScreen()).isFalse()
    }

    @Test
    fun `a decision that never comes stops holding the splash after the limit`() {
        now += StonechatPrivacyGate.MAX_WAIT_FOR_DECISION_MILLIS - 1
        assertThat(gate.keepSplashOnScreen()).isTrue()
        now += 1
        assertThat(gate.keepSplashOnScreen()).isFalse()
    }
}
