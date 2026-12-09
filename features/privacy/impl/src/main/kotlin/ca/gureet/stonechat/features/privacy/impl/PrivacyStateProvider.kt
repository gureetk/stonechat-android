/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.privacy.api.AutoLock

class PrivacyStateProvider : PreviewParameterProvider<PrivacyState> {
    override val values: Sequence<PrivacyState>
        get() = sequenceOf(
            // 0: a new install: no PIN, hiding on (the default).
            aPrivacyState(),
            // 1: a PIN, auto-lock after 5 minutes, a manage-account page.
            aPrivacyState(isPinSet = true, autoLock = AutoLock.Minutes5, canManageAccount = true),
            // 2: hiding off, session not verified (no recovery row).
            aPrivacyState(hideInRecents = false, showSecureBackup = false),
            // 3: the auto-lock choices.
            aPrivacyState(isPinSet = true, showAutoLockDialog = true),
        )
}

fun aPrivacyState(
    showSecureBackup: Boolean = true,
    showSecureBackupBadge: Boolean = false,
    isPinSet: Boolean = false,
    autoLock: AutoLock = AutoLock.DEFAULT,
    hideInRecents: Boolean = true,
    canManageAccount: Boolean = false,
    showAutoLockDialog: Boolean = false,
    eventSink: (PrivacyEvent) -> Unit = {},
) = PrivacyState(
    showSecureBackup = showSecureBackup,
    showSecureBackupBadge = showSecureBackupBadge,
    isPinSet = isPinSet,
    autoLock = autoLock,
    hideInRecents = hideInRecents,
    canManageAccount = canManageAccount,
    showAutoLockDialog = showAutoLockDialog,
    eventSink = eventSink,
)
