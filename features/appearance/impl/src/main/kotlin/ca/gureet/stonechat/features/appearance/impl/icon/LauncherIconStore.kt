/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import android.content.Context
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIconStore.Companion.PREFERENCES_NAME

/**
 * M13a: the stored launcher icon choice, one string in a small SharedPreferences file ([PREFERENCES_NAME]). It is read synchronously
 * at start (by [LauncherIconInitializer]), which a DataStore cannot do without blocking.
 */
class LauncherIconStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun get(): LauncherIcon = LauncherIcon.fromName(preferences.getString(KEY_ICON, null))

    fun set(icon: LauncherIcon) {
        preferences.edit().putString(KEY_ICON, icon.name).apply()
    }

    companion object {
        const val PREFERENCES_NAME = "stonechat_appearance"
        const val KEY_ICON = "launcher_icon"
    }
}
