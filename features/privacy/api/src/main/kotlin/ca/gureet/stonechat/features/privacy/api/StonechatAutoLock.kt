/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.time.Duration

/**
 * M13b: the auto-lock rule that Element's `DefaultLockScreenService` follows (one marked edit there).
 *
 * Element locks with a coroutine `delay` started when the app leaves the foreground, cancelled when it comes back. That timer
 * runs on the monotonic clock, which stops while the phone is in deep sleep, so a phone put down for an hour may never fire
 * it. And a quick return can cancel the timer before it ran, even with "Immediately". So the decision on return is made
 * from the time elapsed since the app left, read from [AutoLockClock] (the clock that keeps counting in deep sleep), and the
 * timer is kept only to lock while the app is still in the background.
 */
interface StonechatAutoLock {
    /** The app left the foreground. Remembers when, and returns how long the background timer should wait. */
    suspend fun onAppBackgrounded(): Duration

    /** The app came back to the foreground. True when it must lock now: the time away reached the setting. Forgets the time. */
    suspend fun shouldLockOnReturn(): Boolean

    /**
     * False from process start until Element's lock service has decided whether the app starts locked (it reads whether a
     * PIN exists in a coroutine). `MainActivity` keeps the splash screen up until then, so no content shows before the lock.
     */
    val isStartupLockDecided: StateFlow<Boolean>

    /** Called by the lock service once its start-up lock check has finished. */
    fun onStartupLockDecided()
}

/** The time since the phone started, deep sleep included (`SystemClock.elapsedRealtime`). A seam for tests. */
fun interface AutoLockClock {
    fun elapsedRealtime(): Duration
}

/**
 * The rule itself, with no Android in it. Element's lock service runs its collector on one coroutine, so the calls never
 * overlap.
 *
 * The setting is read when the app leaves and again when it comes back, and the shorter of the two is used: a setting made
 * stricter while away applies at once, and one made weaker (which needs the app unlocked) never unlocks a lock that was due.
 */
class AutoLockTimer(
    private val settings: PrivacySettings,
    private val clock: AutoLockClock,
) : StonechatAutoLock {
    private var leftAt: Duration? = null
    private var delayWhenLeft: Duration? = null
    private val startupLockDecided = MutableStateFlow(false)

    override suspend fun onAppBackgrounded(): Duration {
        val delay = settings.autoLock.first().delay
        leftAt = clock.elapsedRealtime()
        delayWhenLeft = delay
        return delay
    }

    override suspend fun shouldLockOnReturn(): Boolean {
        val left = leftAt ?: return false
        val delayWhenLeft = delayWhenLeft ?: return false
        leftAt = null
        this.delayWhenLeft = null
        val delayNow = settings.autoLock.first().delay
        val elapsed = clock.elapsedRealtime() - left
        // A clock that went backwards (it should not: elapsedRealtime only grows) counts as a long time away.
        return elapsed.isNegative() || elapsed >= minOf(delayWhenLeft, delayNow)
    }

    override val isStartupLockDecided: StateFlow<Boolean> = startupLockDecided.asStateFlow()

    override fun onStartupLockDecided() {
        startupLockDecided.value = true
    }
}
