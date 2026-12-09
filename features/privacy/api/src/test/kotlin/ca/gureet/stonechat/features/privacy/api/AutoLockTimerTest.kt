/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.api

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// The privacy test module depends on this one, so the api's own tests carry their own small fakes.
private class Settings(autoLock: AutoLock) : PrivacySettings {
    override val hideInRecents = MutableStateFlow(true)
    override val autoLock = MutableStateFlow(autoLock)
    override suspend fun setHideInRecents(hide: Boolean) {
        hideInRecents.value = hide
    }

    override suspend fun setAutoLock(autoLock: AutoLock) {
        this.autoLock.value = autoLock
    }
}

private class Clock(var now: Duration = 1.hours) : AutoLockClock {
    override fun elapsedRealtime() = now
}

class AutoLockTimerTest {
    @Test
    fun `the default is two minutes, Element's grace period`() {
        assertThat(AutoLock.DEFAULT).isEqualTo(AutoLock.Minutes2)
        assertThat(AutoLock.DEFAULT.delay).isEqualTo(2.minutes)
        assertThat(AutoLock.fromName(null)).isEqualTo(AutoLock.Minutes2)
        assertThat(AutoLock.fromName("nonsense")).isEqualTo(AutoLock.Minutes2)
        assertThat(AutoLock.fromName("Hour1")).isEqualTo(AutoLock.Hour1)
    }

    @Test
    fun `the choices are the brief's, in order`() {
        assertThat(AutoLock.entries.map { it.delay }).containsExactly(
            Duration.ZERO, 30.seconds, 1.minutes, 2.minutes, 5.minutes, 15.minutes, 1.hours,
        ).inOrder()
    }

    @Test
    fun `leaving returns the setting as the timer's delay`() = runTest {
        val timer = AutoLockTimer(Settings(AutoLock.Minutes5), Clock())
        assertThat(timer.onAppBackgrounded()).isEqualTo(5.minutes)
    }

    @Test
    fun `no lock on a return before the setting`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Minute1), clock)
        timer.onAppBackgrounded()
        clock.now += 59.seconds
        assertThat(timer.shouldLockOnReturn()).isFalse()
    }

    @Test
    fun `a lock on a return at the setting or after it`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Minute1), clock)
        timer.onAppBackgrounded()
        clock.now += 1.minutes
        assertThat(timer.shouldLockOnReturn()).isTrue()
        timer.onAppBackgrounded()
        clock.now += 3.hours
        assertThat(timer.shouldLockOnReturn()).isTrue()
    }

    @Test
    fun `Immediately locks even on a very quick return`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Immediately), clock)
        assertThat(timer.onAppBackgrounded()).isEqualTo(Duration.ZERO)
        assertThat(timer.shouldLockOnReturn()).isTrue()
        timer.onAppBackgrounded()
        clock.now += 1.milliseconds
        assertThat(timer.shouldLockOnReturn()).isTrue()
    }

    @Test
    fun `a return with no departure (the first foreground) does not lock`() = runTest {
        val timer = AutoLockTimer(Settings(AutoLock.Immediately), Clock())
        assertThat(timer.shouldLockOnReturn()).isFalse()
    }

    @Test
    fun `the departure is forgotten after a return`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Minute1), clock)
        timer.onAppBackgrounded()
        clock.now += 2.minutes
        assertThat(timer.shouldLockOnReturn()).isTrue()
        clock.now += 2.minutes
        assertThat(timer.shouldLockOnReturn()).isFalse()
    }

    @Test
    fun `a setting made stricter while away applies on return`() = runTest {
        val clock = Clock()
        val settings = Settings(AutoLock.Hour1)
        val timer = AutoLockTimer(settings, clock)
        timer.onAppBackgrounded()
        settings.autoLock.value = AutoLock.Seconds30
        clock.now += 31.seconds
        assertThat(timer.shouldLockOnReturn()).isTrue()
    }

    @Test
    fun `a setting made weaker while away does not cancel a lock that was due`() = runTest {
        val clock = Clock()
        val settings = Settings(AutoLock.Seconds30)
        val timer = AutoLockTimer(settings, clock)
        timer.onAppBackgrounded()
        settings.autoLock.value = AutoLock.Hour1
        clock.now += 31.seconds
        assertThat(timer.shouldLockOnReturn()).isTrue()
    }

    @Test
    fun `a clock that went backwards counts as a long time away`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Hour1), clock)
        timer.onAppBackgrounded()
        clock.now -= 1.minutes
        assertThat(timer.shouldLockOnReturn()).isTrue()
    }

    @Test
    fun `the start-up decision starts pending and is set once`() {
        val timer = AutoLockTimer(Settings(AutoLock.DEFAULT), Clock())
        assertThat(timer.isStartupLockDecided.value).isFalse()
        timer.onStartupLockDecided()
        assertThat(timer.isStartupLockDecided.value).isTrue()
    }

    @Test
    fun `audit S2 - departures and returns are stamped when the activities stop and start`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Minute1), clock)
        timer.events.test {
            timer.onActivityStarted()
            assertThat(awaitItem()).isEqualTo(AutoLockEvent.Returned(1.hours))
            // A second activity on top, then the first one stops: still in the foreground.
            timer.onActivityStarted()
            timer.onActivityStopped(isChangingConfigurations = false)
            expectNoEvents()
            clock.now += 1.seconds
            timer.onActivityStopped(isChangingConfigurations = false)
            assertThat(awaitItem()).isEqualTo(AutoLockEvent.Left(1.hours + 1.seconds))
            // A stop with nothing started (an activity from before the callbacks) is ignored.
            timer.onActivityStopped(isChangingConfigurations = false)
            expectNoEvents()
            // Re-created for a configuration change: no departure, and its start is a return with nothing to decide.
            timer.onActivityStarted()
            assertThat(awaitItem()).isInstanceOf(AutoLockEvent.Returned::class.java)
            timer.onActivityStopped(isChangingConfigurations = true)
            expectNoEvents()
        }
    }

    @Test
    fun `audit S2 - the decision uses the stamped times, not the time it is made`() = runTest {
        val clock = Clock()
        val timer = AutoLockTimer(Settings(AutoLock.Minute1), clock)
        val leftAt = clock.now
        // Handled late: 50 seconds of the minute are already gone.
        clock.now += 50.seconds
        assertThat(timer.onAppBackgrounded(leftAt)).isEqualTo(10.seconds)
        // A return stamped 70 seconds after the departure locks, however late it is handled.
        assertThat(timer.shouldLockOnReturn(leftAt + 70.seconds)).isTrue()
        // A return stamped 30 seconds after does not, even when handled long after.
        timer.onAppBackgrounded(leftAt)
        clock.now += 1.hours
        assertThat(timer.shouldLockOnReturn(leftAt + 30.seconds)).isFalse()
    }
}
