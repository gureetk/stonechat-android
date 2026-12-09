/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.privacy.api.AutoLock
import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import ca.gureet.stonechat.features.privacy.api.PrivacySettings
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.features.lockscreen.api.LockScreenService
import io.element.android.libraries.architecture.Presenter
import kotlinx.coroutines.launch

@AssistedInject
class PrivacyPresenter(
    @Assisted private val params: PrivacyEntryPoint.Params,
    private val privacySettings: PrivacySettings,
    private val lockScreenService: LockScreenService,
) : Presenter<PrivacyState> {
    @AssistedFactory
    interface Factory {
        fun create(params: PrivacyEntryPoint.Params): PrivacyPresenter
    }

    @Composable
    override fun present(): PrivacyState {
        val scope = rememberCoroutineScope()
        val isPinSet by remember { lockScreenService.isPinSetup() }.collectAsState(initial = false)
        val autoLock by remember { privacySettings.autoLock }.collectAsState(initial = AutoLock.DEFAULT)
        val hideInRecents by remember { privacySettings.hideInRecents }.collectAsState(initial = PrivacySettingsStore.DEFAULT_HIDE_IN_RECENTS)
        var showAutoLockDialog by remember { mutableStateOf(false) }

        fun handleEvent(event: PrivacyEvent) {
            when (event) {
                PrivacyEvent.OpenAutoLockDialog -> showAutoLockDialog = true
                PrivacyEvent.DismissAutoLockDialog -> showAutoLockDialog = false
                is PrivacyEvent.SetAutoLock -> {
                    showAutoLockDialog = false
                    scope.launch { privacySettings.setAutoLock(event.autoLock) }
                }
                is PrivacyEvent.SetHideInRecents -> scope.launch { privacySettings.setHideInRecents(event.hide) }
            }
        }

        return PrivacyState(
            showSecureBackup = params.showSecureBackup,
            showSecureBackupBadge = params.showSecureBackupBadge,
            isPinSet = isPinSet,
            autoLock = autoLock,
            hideInRecents = hideInRecents,
            canManageAccount = params.accountManagementUrl != null,
            showAutoLockDialog = showAutoLockDialog && isPinSet,
            eventSink = ::handleEvent,
        )
    }
}
