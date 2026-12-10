/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import ca.gureet.stonechat.features.privacy.api.AutoLock
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PrivacySettingsStoreTest {
    @Test
    fun `hide in recents is on and auto-lock is two minutes by default`() = runTest {
        val store = PrivacySettingsStore(FakePreferenceDataStoreFactory())
        assertThat(store.hideInRecents.first()).isTrue()
        assertThat(store.autoLock.first()).isEqualTo(AutoLock.Minutes2)
    }

    @Test
    fun `the settings are stored`() = runTest {
        val store = PrivacySettingsStore(FakePreferenceDataStoreFactory())
        store.setHideInRecents(false)
        store.setAutoLock(AutoLock.Immediately)
        assertThat(store.hideInRecents.first()).isFalse()
        assertThat(store.autoLock.first()).isEqualTo(AutoLock.Immediately)
        store.setHideInRecents(true)
        assertThat(store.hideInRecents.first()).isTrue()
    }
}
