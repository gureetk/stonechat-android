/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
 *
 * M13b audit S2: the departure and the return are stamped by the app's own activity callbacks ([onActivityStopped],
 * [onActivityStarted]) at the moment they happen, not when `ProcessLifecycleOwner` reports them 700 ms later on the clock
 * that stops in deep sleep, and they reach Element's lock service as [events] that are never merged or dropped.
 */
interface StonechatAutoLock {
    /** Departures and returns in the order they happened, each with its time on [AutoLockClock]. Element's lock service collects them. */
    val events: Flow<AutoLockEvent>

    /** An activity of the app started. The first one started after none were is a return. Main thread. */
    fun onActivityStarted()

    /** An activity of the app stopped. The last one to stop is a departure, unless it is only being re-created. Main thread. */
    fun onActivityStopped(isChangingConfigurations: Boolean)

    /** The app left the foreground at [leftAt] (now when null). Remembers it, and returns how long the background timer should still wait. */
    suspend fun onAppBackgrounded(leftAt: Duration? = null): Duration

    /** The app came back at [returnedAt] (now when null). True when it must lock now: the time away reached the setting. Forgets the departure. */
    suspend fun shouldLockOnReturn(returnedAt: Duration? = null): Boolean

    /**
     * False from process start until Element's lock service has decided whether the app starts locked (it reads whether a
     * PIN exists in a coroutine). `MainActivity` keeps the splash screen up until then, so no content shows before the lock.
     */
    val isStartupLockDecided: StateFlow<Boolean>

    /** Called by the lock service once its start-up lock check has finished. */
    fun onStartupLockDecided()
}

/** M13b audit S2: what the activity callbacks saw, with the time it happened. */
sealed interface AutoLockEvent {
    val at: Duration

    data class Left(override val at: Duration) : AutoLockEvent

    data class Returned(override val at: Duration) : AutoLockEvent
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

    // Touched only on the main thread, by the activity callbacks.
    private var startedActivities = 0

    // A departure and a return come one after the other, so a small buffer never fills; it is not a conflated state, so a quick
    // return can never hide the departure before it.
    private val eventsFlow = MutableSharedFlow<AutoLockEvent>(extraBufferCapacity = 64)
    override val events: Flow<AutoLockEvent> = eventsFlow.asSharedFlow()

    override fun onActivityStarted() {
        startedActivities++
        if (startedActivities == 1) eventsFlow.tryEmit(AutoLockEvent.Returned(clock.elapsedRealtime()))
    }

    override fun onActivityStopped(isChangingConfigurations: Boolean) {
        // An activity started before the callbacks were registered: not counted, so its stop is not either.
        if (startedActivities == 0) return
        startedActivities--
        if (startedActivities == 0 && !isChangingConfigurations) eventsFlow.tryEmit(AutoLockEvent.Left(clock.elapsedRealtime()))
    }

    override suspend fun onAppBackgrounded(leftAt: Duration?): Duration {
        val delay = settings.autoLock.first().delay
        val left = leftAt ?: clock.elapsedRealtime()
        this.leftAt = left
        delayWhenLeft = delay
        // The timer starts when the service hears of the departure; the time since the departure already counts.
        return (delay - (clock.elapsedRealtime() - left)).coerceIn(Duration.ZERO, delay)
    }

    override suspend fun shouldLockOnReturn(returnedAt: Duration?): Boolean {
        val left = leftAt ?: return false
        val delayWhenLeft = delayWhenLeft ?: return false
        leftAt = null
        this.delayWhenLeft = null
        val delayNow = settings.autoLock.first().delay
        val elapsed = (returnedAt ?: clock.elapsedRealtime()) - left
        // A clock that went backwards (it should not: elapsedRealtime only grows) counts as a long time away.
        return elapsed.isNegative() || elapsed >= minOf(delayWhenLeft, delayNow)
    }

    override val isStartupLockDecided: StateFlow<Boolean> = startupLockDecided.asStateFlow()

    override fun onStartupLockDecided() {
        startupLockDecided.value = true
    }
}
