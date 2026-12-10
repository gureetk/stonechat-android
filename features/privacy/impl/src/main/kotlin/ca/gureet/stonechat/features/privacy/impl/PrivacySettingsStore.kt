/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import ca.gureet.stonechat.features.privacy.api.AutoLock
import ca.gureet.stonechat.features.privacy.api.PrivacySettings
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val hideInRecentsKey = booleanPreferencesKey("hide_in_recents")
private val autoLockKey = stringPreferencesKey("auto_lock")

/**
 * M13b: the Privacy and security settings, in a DataStore made through Element's factory (file `stonechat_privacy`).
 * One instance for the app: a DataStore file must have one owner.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class PrivacySettingsStore(
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) : PrivacySettings {
    private val store = preferenceDataStoreFactory.create("stonechat_privacy")

    override val hideInRecents: Flow<Boolean> = store.data
        .map { prefs -> prefs[hideInRecentsKey] ?: DEFAULT_HIDE_IN_RECENTS }
        .distinctUntilChanged()

    override val autoLock: Flow<AutoLock> = store.data
        .map { prefs -> AutoLock.fromName(prefs[autoLockKey]) }
        .distinctUntilChanged()

    override suspend fun setHideInRecents(hide: Boolean) {
        store.edit { it[hideInRecentsKey] = hide }
    }

    override suspend fun setAutoLock(autoLock: AutoLock) {
        store.edit { it[autoLockKey] = autoLock.name }
    }

    companion object {
        /** Brief decision 7: on by default. */
        const val DEFAULT_HIDE_IN_RECENTS = true
    }
}
