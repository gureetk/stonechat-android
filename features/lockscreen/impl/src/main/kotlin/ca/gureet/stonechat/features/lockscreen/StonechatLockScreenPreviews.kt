/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.lockscreen

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewParameter
import io.element.android.features.lockscreen.impl.settings.LockScreenSettingsState
import io.element.android.features.lockscreen.impl.settings.LockScreenSettingsStatePreviewParam
import io.element.android.features.lockscreen.impl.settings.LockScreenSettingsView
import io.element.android.features.lockscreen.impl.setup.biometric.SetupBiometricState
import io.element.android.features.lockscreen.impl.setup.biometric.SetupBiometricStatePreviewParam
import io.element.android.features.lockscreen.impl.setup.biometric.SetupBiometricView
import io.element.android.features.lockscreen.impl.setup.pin.SetupPinState
import io.element.android.features.lockscreen.impl.setup.pin.SetupPinStatePreviewParam
import io.element.android.features.lockscreen.impl.setup.pin.SetupPinView
import io.element.android.features.lockscreen.impl.unlock.PinUnlockState
import io.element.android.features.lockscreen.impl.unlock.PinUnlockStatePreviewParam
import io.element.android.features.lockscreen.impl.unlock.PinUnlockView
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight

// M13b: Element's app-lock screens, restyled only through the theme's tokens, rendered in Day and Night under Stonechat's
// package so Stonechat's preview module (features/networks/uitests) renders them. Same states as Element's own previews.

@PreviewsDayNight
@Composable
internal fun StonechatPinUnlockPreview(@PreviewParameter(PinUnlockStatePreviewParam::class) state: PinUnlockState) = ElementPreview {
    PinUnlockView(state = state, isInAppUnlock = false, onCancel = {})
}

@PreviewsDayNight
@Composable
internal fun StonechatSetupPinPreview(@PreviewParameter(SetupPinStatePreviewParam::class) state: SetupPinState) = ElementPreview {
    SetupPinView(state = state, onBackClick = {})
}

@PreviewsDayNight
@Composable
internal fun StonechatSetupBiometricPreview(@PreviewParameter(SetupBiometricStatePreviewParam::class) state: SetupBiometricState) = ElementPreview {
    SetupBiometricView(state = state)
}

@PreviewsDayNight
@Composable
internal fun StonechatLockScreenSettingsPreview(
    @PreviewParameter(LockScreenSettingsStatePreviewParam::class) state: LockScreenSettingsState,
) = ElementPreview {
    LockScreenSettingsView(state = state, onChangePinClick = {}, onBackClick = {})
}
