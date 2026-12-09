/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import android.content.Context
import android.os.PowerManager
import dev.zacsweers.metro.Inject
import io.element.android.libraries.di.annotations.ApplicationContext

/** M14: whether Android may put the distributor to sleep. Asking about another app needs no permission. */
@Inject
class DistributorBattery(
    @ApplicationContext private val context: Context,
) {
    fun isRestricted(packageName: String): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return !powerManager.isIgnoringBatteryOptimizations(packageName)
    }
}
