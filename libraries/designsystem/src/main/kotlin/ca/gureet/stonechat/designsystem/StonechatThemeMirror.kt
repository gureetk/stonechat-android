/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.designsystem

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import io.element.android.compound.theme.Theme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * M13a: Stonechat's theme default and the start-up mirror of the theme choice.
 *
 * The choice itself is Element's (`AppPreferencesStore.getThemeFlow()`, a DataStore). Reading a DataStore synchronously at start-up
 * froze the slow CI emulator before (M4), but the window and the splash need the night mode before Compose runs. So the choice is
 * mirrored, as one plain string that is not sensitive, in a small [android.content.SharedPreferences] file that
 * `ElementXApplication.onCreate` reads. `ElementThemeApp` writes the mirror each time it collects the theme, so a mismatch (a restored
 * backup, a first start after an update) is corrected on the next theme collection.
 */
object StonechatThemeMirror {
    /** The SharedPreferences file. Not backed up (the app has `allowBackup="false"`). */
    const val PREFERENCES_NAME = "stonechat_theme_mirror"

    /** The key: the [Theme] name. */
    const val KEY_THEME = "theme"

    /** Stonechat's default: dark, for new installs and for every install that never chose (brief M13, decision 1). */
    val DEFAULT_THEME = Theme.Dark

    /** The stored theme, or [DEFAULT_THEME] when nothing (or something unknown) is stored. */
    fun read(context: Context): Theme {
        val stored = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE).getString(KEY_THEME, null)
        return parse(stored)
    }

    /** Writes [theme] if it differs from what is stored. */
    fun write(context: Context, theme: Theme) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        if (preferences.getString(KEY_THEME, null) != theme.name) {
            preferences.edit().putString(KEY_THEME, theme.name).apply()
        }
    }

    /** Sets AppCompat's night mode from the mirror. Called early in `ElementXApplication.onCreate`. */
    fun applyAtStart(context: Context) {
        AppCompatDelegate.setDefaultNightMode(nightModeFor(read(context)))
    }

    fun parse(value: String?): Theme {
        return Theme.entries.firstOrNull { it.name == value } ?: DEFAULT_THEME
    }

    fun nightModeFor(theme: Theme): Int = when (theme) {
        Theme.System -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        Theme.Light -> AppCompatDelegate.MODE_NIGHT_NO
        Theme.Dark, Theme.Black -> AppCompatDelegate.MODE_NIGHT_YES
    }
}

/**
 * M13a: Element stores nothing until the user chooses, and reads "nothing" as System. Stonechat reads it as Dark
 * ([StonechatThemeMirror.DEFAULT_THEME]). Applied before Element's `mapToTheme`.
 */
fun Flow<String?>.withStonechatDefaultTheme(): Flow<String?> = map { it ?: StonechatThemeMirror.DEFAULT_THEME.name }
