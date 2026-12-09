/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import android.content.Context
import androidx.startup.Initializer
import timber.log.Timber

/**
 * M13a: at every start, sets the launcher aliases again if they do not match the stored icon (for example after the app was closed
 * half way through a switch). Declared in this module's manifest, which merges into the app's InitializationProvider, so no Element
 * file is edited for it.
 */
class LauncherIconInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        runCatching {
            val setting = LauncherIconStore(context).get()
            if (LauncherIconSwitcher(AndroidLauncherComponents(context)).ensureMatches(setting)) {
                Timber.i("Launcher icon aliases set again to match the setting $setting")
            }
        }.onFailure { Timber.w(it, "Could not check the launcher icon") }
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
