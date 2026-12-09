/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import ca.gureet.stonechat.features.privacy.api.AutoLock

/** M13b: the Privacy and security screen. */
data class PrivacyState(
    /** Element's rule for its Encryption row: hidden while this session still needs verifying. */
    val showSecureBackup: Boolean,
    val showSecureBackupBadge: Boolean,
    val isPinSet: Boolean,
    val autoLock: AutoLock,
    val hideInRecents: Boolean,
    val canManageAccount: Boolean,
    val showAutoLockDialog: Boolean,
    val eventSink: (PrivacyEvent) -> Unit,
) {
    /** Brief decision 8: the choice appears only while a PIN is set. */
    val showAutoLock: Boolean get() = isPinSet
}

sealed interface PrivacyEvent {
    data object OpenAutoLockDialog : PrivacyEvent
    data object DismissAutoLockDialog : PrivacyEvent
    data class SetAutoLock(val autoLock: AutoLock) : PrivacyEvent
    data class SetHideInRecents(val hide: Boolean) : PrivacyEvent
}
