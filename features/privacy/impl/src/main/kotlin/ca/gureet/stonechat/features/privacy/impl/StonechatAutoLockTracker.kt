/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import android.app.Activity
import android.app.Application
import android.os.Bundle
import ca.gureet.stonechat.features.privacy.api.StonechatAutoLock
import io.element.android.libraries.architecture.bindings

/**
 * M13b audit S2: called once by `ElementXApplication.onCreate` (one marked edit), before any activity starts. Tells the
 * auto-lock rule the moment the app's last activity stops and the moment one starts again, so a phone that sleeps right
 * after the app leaves (inside `ProcessLifecycleOwner`'s 700 ms delay) still has its departure stamped, and a return that
 * cancels that delayed report is still seen.
 */
fun Application.installStonechatAutoLockTracker() {
    registerActivityLifecycleCallbacks(AutoLockActivityCallbacks(bindings<PrivacyBindings>().stonechatAutoLock()))
}

private class AutoLockActivityCallbacks(
    private val autoLock: StonechatAutoLock,
) : Application.ActivityLifecycleCallbacks {
    override fun onActivityStarted(activity: Activity) = autoLock.onActivityStarted()

    override fun onActivityStopped(activity: Activity) = autoLock.onActivityStopped(activity.isChangingConfigurations)

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
