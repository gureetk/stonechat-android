/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.enterprise.impl

import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.enterprise.api.SessionEnterpriseService
import io.element.android.libraries.di.SessionScope

@ContributesBinding(SessionScope::class)
class DefaultSessionEnterpriseService : SessionEnterpriseService {
    override suspend fun init() = Unit
    override suspend fun tweakMasUrl(url: String): String = url
    // STONECHAT (M13b): Element Call is hidden (no call service is configured; bridged chats do not carry Matrix calls). This hides the
    // room call button, the call entries of room details and user profiles. Return true to bring them back.
    override suspend fun isElementCallAvailable(): Boolean = false
    override suspend fun isEncryptionDisabledByHomeserver(): Boolean = false
    override suspend fun arePublicRoomsDisabledByHomeserver(): Boolean = false
}
