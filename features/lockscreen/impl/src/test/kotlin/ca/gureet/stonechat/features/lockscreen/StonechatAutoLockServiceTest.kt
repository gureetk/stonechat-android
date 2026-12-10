/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.lockscreen

import ca.gureet.stonechat.features.privacy.api.AutoLock
import ca.gureet.stonechat.features.privacy.api.AutoLockTimer
import ca.gureet.stonechat.features.privacy.test.FakeAutoLockClock
import ca.gureet.stonechat.features.privacy.test.FakePrivacySettings
import com.google.common.truth.Truth.assertThat
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.impl.DefaultLockScreenService
import io.element.android.features.lockscreen.impl.biometric.BiometricAuthenticator
import io.element.android.features.lockscreen.impl.biometric.BiometricAuthenticatorManager
import io.element.android.features.lockscreen.impl.biometric.FakeBiometricAuthenticatorManager
import io.element.android.features.lockscreen.impl.fixtures.aLockScreenConfig
import io.element.android.features.lockscreen.impl.pin.createDefaultPinCodeManager
import io.element.android.features.lockscreen.impl.pin.storage.InMemoryLockScreenStore
import io.element.android.libraries.cryptography.test.SimpleSecretKeyRepository
import io.element.android.libraries.sessionstorage.test.observer.FakeSessionObserver
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Captures the service's biometric callback, which Element's fake drops. */
private class CapturingBiometricAuthenticatorManager(
    private val delegate: BiometricAuthenticatorManager = FakeBiometricAuthenticatorManager(),
) : BiometricAuthenticatorManager by delegate {
    val callbacks = mutableListOf<BiometricAuthenticator.Callback>()

    override fun addCallback(callback: BiometricAuthenticator.Callback) {
        callbacks += callback
    }
}

/**
 * M13b: Element's lock service with Stonechat's auto-lock (brief Part 7). The test scheduler's virtual time stands for the
 * monotonic clock that `delay` uses (it stops in deep sleep); [FakeAutoLockClock] stands for `elapsedRealtime`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StonechatAutoLockServiceTest {
    private val clock = FakeAutoLockClock(now = 10.hours)
    private val settings = FakePrivacySettings()
    private val foreground = FakeAppForegroundStateService(initialForegroundValue = true)
    private val secretKeyRepository = SimpleSecretKeyRepository()
    private val lockScreenStore = InMemoryLockScreenStore()
    private val biometric = CapturingBiometricAuthenticatorManager()
    private val pinCodeManager = createDefaultPinCodeManager(lockScreenStore = lockScreenStore, secretKeyRepository = secretKeyRepository)
    private val autoLock = AutoLockTimer(settings, clock)

    private fun TestScope.createService(): DefaultLockScreenService {
        val service = DefaultLockScreenService(
            lockScreenConfig = aLockScreenConfig(),
            lockScreenStore = lockScreenStore,
            pinCodeManager = pinCodeManager,
            coroutineScope = backgroundScope,
            sessionObserver = FakeSessionObserver(),
            appForegroundStateService = foreground,
            biometricAuthenticatorManager = biometric,
            stonechatAutoLock = autoLock,
        )
        runCurrent()
        // The app's first activity starts (what the activity callbacks report in the app).
        autoLock.onActivityStarted()
        runCurrent()
        return service
    }

    /** A real PIN through Element's manager: its "has a PIN" check also needs the encrypted code, not only the key. */
    private suspend fun setPin() {
        pinCodeManager.createPinCode("2580")
    }

    private fun TestScope.goToBackground() {
        autoLock.onActivityStopped(isChangingConfigurations = false)
        runCurrent()
    }

    private fun TestScope.comeBack() {
        autoLock.onActivityStarted()
        runCurrent()
    }

    @Test
    fun `the start-up lock decision is reported once the check has run`() = runTest {
        val autoLock = AutoLockTimer(settings, clock)
        assertThat(autoLock.isStartupLockDecided.value).isFalse()
        DefaultLockScreenService(
            lockScreenConfig = aLockScreenConfig(),
            lockScreenStore = lockScreenStore,
            pinCodeManager = pinCodeManager,
            coroutineScope = backgroundScope,
            sessionObserver = FakeSessionObserver(),
            appForegroundStateService = foreground,
            biometricAuthenticatorManager = biometric,
            stonechatAutoLock = autoLock,
        )
        runCurrent()
        assertThat(autoLock.isStartupLockDecided.value).isTrue()
    }

    @Test
    fun `with a PIN the app starts locked`() = runTest {
        setPin()
        val service = createService()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `the timer locks at the setting while the app is in the background`() = runTest {
        val service = createService()
        setPin()
        goToBackground()
        advanceTimeBy(2.minutes - 1.seconds)
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
        advanceTimeBy(1.seconds + 1.milliseconds)
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `no lock on a return before the setting`() = runTest {
        val service = createService()
        setPin()
        goToBackground()
        advanceTimeBy(1.minutes)
        clock.advanceBy(1.minutes)
        comeBack()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
        // The cancelled timer never locks later.
        advanceTimeBy(5.minutes)
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
    }

    @Test
    fun `deep sleep - the timer never fired but the elapsed clock passed the setting, so the app locks on return`() = runTest {
        settings.setAutoLock(AutoLock.Hour1)
        val service = createService()
        setPin()
        goToBackground()
        // The phone sleeps: the monotonic clock (virtual time) does not move, elapsedRealtime does.
        clock.advanceBy(2.hours)
        comeBack()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `Immediately locks on a quick return`() = runTest {
        settings.setAutoLock(AutoLock.Immediately)
        val service = createService()
        setPin()
        goToBackground()
        comeBack()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `a setting made stricter while in the background applies on return`() = runTest {
        settings.setAutoLock(AutoLock.Hour1)
        val service = createService()
        setPin()
        goToBackground()
        settings.setAutoLock(AutoLock.Seconds30)
        clock.advanceBy(31.seconds)
        comeBack()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `with no PIN the app never locks`() = runTest {
        settings.setAutoLock(AutoLock.Immediately)
        val service = createService()
        goToBackground()
        advanceTimeBy(3.hours)
        clock.advanceBy(3.hours)
        comeBack()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
    }

    @Test
    fun `biometric success unlocks and resets the wrong-PIN counter`() = runTest {
        setPin()
        val service = createService()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
        lockScreenStore.onWrongPin()
        assertThat(lockScreenStore.getRemainingPinCodeAttemptsNumber()).isEqualTo(2)
        biometric.callbacks.forEach { it.onBiometricAuthenticationSuccess() }
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
        assertThat(lockScreenStore.getRemainingPinCodeAttemptsNumber()).isEqualTo(3)
    }

    @Test
    fun `audit S2 - deep sleep before the service hears of the departure still locks on return`() = runTest {
        settings.setAutoLock(AutoLock.Minute1)
        val service = createService()
        setPin()
        // The last activity stops and the phone sleeps at once: nothing runs until it wakes.
        autoLock.onActivityStopped(isChangingConfigurations = false)
        clock.advanceBy(2.hours)
        // On wake the activity starts again before the service has handled anything.
        autoLock.onActivityStarted()
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `audit S2 - the background timer counts from the departure, not from when the service heard of it`() = runTest {
        val service = createService()
        setPin()
        autoLock.onActivityStopped(isChangingConfigurations = false)
        clock.advanceBy(90.seconds)
        runCurrent()
        // 2 minutes from the departure: 30 more seconds on the timer.
        advanceTimeBy(30.seconds + 1.milliseconds)
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Locked)
    }

    @Test
    fun `a configuration change is not a departure`() = runTest {
        settings.setAutoLock(AutoLock.Immediately)
        val service = createService()
        setPin()
        autoLock.onActivityStopped(isChangingConfigurations = true)
        autoLock.onActivityStarted()
        runCurrent()
        advanceTimeBy(1.seconds)
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
    }

    @Test
    fun `moving between the app's own activities is not a departure`() = runTest {
        settings.setAutoLock(AutoLock.Immediately)
        val service = createService()
        setPin()
        // A second activity starts before the first one stops.
        autoLock.onActivityStarted()
        autoLock.onActivityStopped(isChangingConfigurations = false)
        runCurrent()
        advanceTimeBy(1.seconds)
        runCurrent()
        assertThat(service.lockState.value).isEqualTo(LockScreenLockState.Unlocked)
    }
}
