/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.designsystem

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.theme.Theme
import io.element.android.compound.theme.mapToTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

@RunWith(AndroidJUnit4::class)
class StonechatThemeMirrorTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun `nothing stored reads as Dark`() {
        context.getSharedPreferences(StonechatThemeMirror.PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        assertThat(StonechatThemeMirror.read(context)).isEqualTo(Theme.Dark)
    }

    @Test
    fun `the mirror is written and read back`() {
        Theme.entries.forEach { theme ->
            StonechatThemeMirror.write(context, theme)
            assertThat(StonechatThemeMirror.read(context)).isEqualTo(theme)
        }
    }

    @Test
    fun `an unknown stored value reads as Dark`() {
        context.getSharedPreferences(StonechatThemeMirror.PREFERENCES_NAME, Context.MODE_PRIVATE).edit()
            .putString(StonechatThemeMirror.KEY_THEME, "Sepia").commit()
        assertThat(StonechatThemeMirror.read(context)).isEqualTo(Theme.Dark)
    }

    @Test
    fun `each theme maps to its night mode`() {
        assertThat(StonechatThemeMirror.nightModeFor(Theme.System)).isEqualTo(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        assertThat(StonechatThemeMirror.nightModeFor(Theme.Light)).isEqualTo(AppCompatDelegate.MODE_NIGHT_NO)
        assertThat(StonechatThemeMirror.nightModeFor(Theme.Dark)).isEqualTo(AppCompatDelegate.MODE_NIGHT_YES)
        assertThat(StonechatThemeMirror.nightModeFor(Theme.Black)).isEqualTo(AppCompatDelegate.MODE_NIGHT_YES)
    }

    @Test
    fun `applying at start sets the stored night mode`() {
        StonechatThemeMirror.write(context, Theme.Light)
        StonechatThemeMirror.applyAtStart(context)
        assertThat(AppCompatDelegate.getDefaultNightMode()).isEqualTo(AppCompatDelegate.MODE_NIGHT_NO)
        StonechatThemeMirror.write(context, Theme.Dark)
        StonechatThemeMirror.applyAtStart(context)
        assertThat(AppCompatDelegate.getDefaultNightMode()).isEqualTo(AppCompatDelegate.MODE_NIGHT_YES)
    }

    @Test
    fun `the stored DataStore value maps to the theme, with Dark when nothing is stored`() = runTest {
        suspend fun map(stored: String?) = flowOf(stored).withStonechatDefaultTheme().mapToTheme(allowBlackTheme = false).first()
        assertThat(map(null)).isEqualTo(Theme.Dark)
        assertThat(map("Light")).isEqualTo(Theme.Light)
        assertThat(map("System")).isEqualTo(Theme.System)
        assertThat(map("Dark")).isEqualTo(Theme.Dark)
        // Element's own rule, unchanged: Black falls back to Dark while its feature flag is off.
        assertThat(map("Black")).isEqualTo(Theme.Dark)
    }
}
