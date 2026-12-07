/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.di

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Login IDs to sign in again, by a random key. In memory only: login IDs can be phone numbers, so navigation state
 * (which is saved to disk) holds the key, never the ID. After the app was stopped, a saved key finds nothing.
 */
internal class ReconnectKeys {
    private val loginIds = ConcurrentHashMap<String, String>()

    /** Keeps [loginId] in memory and gives a random key that stands for it. */
    fun remember(loginId: String): String {
        val key = UUID.randomUUID().toString()
        loginIds[key] = loginId
        return key
    }

    /** The login ID behind a key from [remember], or null when it is not known. */
    fun loginId(key: String): String? = loginIds[key]
}
