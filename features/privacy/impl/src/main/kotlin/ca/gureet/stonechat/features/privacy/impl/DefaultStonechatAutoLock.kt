/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import android.os.SystemClock
import ca.gureet.stonechat.features.privacy.api.AutoLockClock
import ca.gureet.stonechat.features.privacy.api.AutoLockTimer
import ca.gureet.stonechat.features.privacy.api.PrivacySettings
import ca.gureet.stonechat.features.privacy.api.StonechatAutoLock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** M13b: `SystemClock.elapsedRealtime`, which keeps counting while the phone is in deep sleep (unlike `delay`'s uptime clock). */
object SystemAutoLockClock : AutoLockClock {
    override fun elapsedRealtime(): Duration = SystemClock.elapsedRealtime().milliseconds
}

/** M13b: the auto-lock rule ([AutoLockTimer]) on the real clock, one for the app, injected into Element's lock service. */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultStonechatAutoLock(
    privacySettings: PrivacySettings,
) : StonechatAutoLock by AutoLockTimer(privacySettings, SystemAutoLockClock)
