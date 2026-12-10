/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import ca.gureet.stonechat.features.privacy.api.PrivacySettings
import ca.gureet.stonechat.features.privacy.api.StonechatAutoLock
import ca.gureet.stonechat.libraries.stonechatui.securewindow.SecureWindowSwitch
import ca.gureet.stonechat.libraries.stonechatui.securewindow.asFlagWindow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.api.LockScreenService
import io.element.android.libraries.architecture.bindings
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber

/** M13b: what [installStonechatPrivacy] needs from the app graph. */
@ContributesTo(AppScope::class)
interface PrivacyBindings {
    fun privacySettings(): PrivacySettings

    fun stonechatAutoLock(): StonechatAutoLock

    fun lockScreenService(): LockScreenService
}

/**
 * M13b: called by `MainActivity.onCreate` in place of Element's `LockScreenService.handleSecureFlag` (one marked edit).
 *
 * 1. "Hide content in recent apps": the window holds FLAG_SECURE while the switch is on, as one holder in the
 *    `SecureWindowFlag` scheme, so the login screens' own holds (QR and codes) can come and go without clearing it. The
 *    flag is held from the first moment, before the stored value arrives, and released only if the switch is off.
 *    M13b audit S4 (owner's decision): while a PIN is set the flag is held whatever the switch says, as Element does, so a
 *    locked app never shows its last screen in recent apps.
 * 2. The cold-start gate: the returned [StonechatPrivacyGate] tells the splash screen to stay up until Element's lock
 *    service has decided whether the app starts locked, and while it is locked, so no content draws before the lock.
 */
fun ComponentActivity.installStonechatPrivacy(): StonechatPrivacyGate {
    val bindings = bindings<PrivacyBindings>()
    // Asking for the service here also creates it, which starts its start-up lock check.
    val lockScreenService = bindings.lockScreenService()
    val hideSwitch = SecureWindowSwitch(window.asFlagWindow())
    hideSwitch.set(true)
    lifecycleScope.launch {
        combine(bindings.privacySettings().hideInRecents, lockScreenService.isPinSetup()) { hide, pin -> isHiddenInRecents(hide, pin) }
            .collect { hide -> hideSwitch.set(hide) }
    }
    return StonechatPrivacyGate(
        autoLock = bindings.stonechatAutoLock(),
        lockScreenService = lockScreenService,
        startedAtMillis = SystemClock.elapsedRealtime(),
        nowMillis = SystemClock::elapsedRealtime,
    )
}

/** M13b audit S4: the switch, or a PIN, hides the app in recent apps. */
fun isHiddenInRecents(switchOn: Boolean, isPinSet: Boolean): Boolean = switchOn || isPinSet

/**
 * M13b: decides whether the splash screen stays up. True while the start-up lock decision is pending (for at most
 * [MAX_WAIT_FOR_DECISION_MILLIS], so a broken check cannot leave the app on its splash screen forever), and while the app
 * is locked (Element then shows its unlock screen over this activity).
 */
class StonechatPrivacyGate(
    private val autoLock: StonechatAutoLock,
    private val lockScreenService: LockScreenService,
    private val startedAtMillis: Long,
    private val nowMillis: () -> Long,
) {
    private var timeoutLogged = false

    fun keepSplashOnScreen(): Boolean {
        if (lockScreenService.lockState.value == LockScreenLockState.Locked) return true
        if (autoLock.isStartupLockDecided.value) return false
        if (nowMillis() - startedAtMillis < MAX_WAIT_FOR_DECISION_MILLIS) return true
        if (!timeoutLogged) {
            timeoutLogged = true
            Timber.w("Start-up lock check still pending after $MAX_WAIT_FOR_DECISION_MILLIS ms; showing the app")
        }
        return false
    }

    companion object {
        const val MAX_WAIT_FOR_DECISION_MILLIS = 5_000L
    }
}
