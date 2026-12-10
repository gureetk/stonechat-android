/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * M14: the push choices per account, in a DataStore made through Element's factory (file `stonechat_push`): "Not now" on the
 * setup screen (removes the inbox banner for good) and "Never use the public gateway". Both default to false.
 * One instance for the app: a DataStore file must have one owner.
 */
@SingleIn(AppScope::class)
@Inject
class PushSetupStore(
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) {
    private val store = preferenceDataStoreFactory.create("stonechat_push")

    fun notNow(sessionId: SessionId): Flow<Boolean> = flag(notNowKey(sessionId))

    suspend fun setNotNow(sessionId: SessionId, value: Boolean) {
        store.edit { it[notNowKey(sessionId)] = value }
    }

    fun onlyOwnGateway(sessionId: SessionId): Flow<Boolean> = flag(onlyOwnGatewayKey(sessionId))

    suspend fun setOnlyOwnGateway(sessionId: SessionId, value: Boolean) {
        store.edit { it[onlyOwnGatewayKey(sessionId)] = value }
    }

    private fun flag(key: androidx.datastore.preferences.core.Preferences.Key<Boolean>): Flow<Boolean> =
        store.data.map { it[key] ?: false }.distinctUntilChanged()

    private fun notNowKey(sessionId: SessionId) = booleanPreferencesKey("not_now_${sessionId.value}")

    private fun onlyOwnGatewayKey(sessionId: SessionId) = booleanPreferencesKey("only_own_gateway_${sessionId.value}")
}
