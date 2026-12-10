/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.api

import kotlinx.coroutines.flow.Flow

/** M13b: the settings of the Privacy and security screen. One store for the whole app (not per account). */
interface PrivacySettings {
    /** Blank the app in the recent-apps screen and block screenshots and screen recording (FLAG_SECURE). Default true. */
    val hideInRecents: Flow<Boolean>

    /** How long the app may stay in the background before it locks, while a PIN is set. Default [AutoLock.DEFAULT]. */
    val autoLock: Flow<AutoLock>

    suspend fun setHideInRecents(hide: Boolean)

    suspend fun setAutoLock(autoLock: AutoLock)
}
