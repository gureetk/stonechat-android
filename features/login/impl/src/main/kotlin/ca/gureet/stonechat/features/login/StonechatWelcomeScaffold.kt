/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ca.gureet.stonechat.libraries.stonechatui.StonechatWelcomeView
import io.element.android.features.login.impl.R
import io.element.android.features.login.impl.screens.onboarding.OnBoardingEvent
import io.element.android.features.login.impl.screens.onboarding.OnBoardingState
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * M9: Stonechat's welcome screen for the first account, in place of Element's logo-and-gradient page. It does what
 * `OnBoardingButtons` and `AddFirstAccountScaffold` do (same events, same callbacks), with the mockup's look.
 *
 * "Sign in with QR code" is not offered: QR sign-in needs the homeserver to support it, and Tuwunel and Continuwuity
 * were not confirmed to. To bring the button back, pass `onSignInWithQrCode` when `state.canLoginWithQrCode` is true.
 */
@Composable
internal fun StonechatWelcomeScaffold(
    state: OnBoardingState,
    loginView: @Composable () -> Unit,
    onBackClick: () -> Unit,
    onDeveloperSettingsClick: () -> Unit,
    onSignIn: (mustChooseAccountProvider: Boolean) -> Unit,
    onCreateAccount: () -> Unit,
    onReportProblem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoading by remember(state.loginModeState.loginMode) {
        derivedStateOf { state.loginModeState.loginMode is AsyncData.Loading }
    }
    val defaultAccountProvider = state.defaultAccountProvider
    StonechatWelcomeView(
        modifier = modifier,
        primaryText = if (defaultAccountProvider == null) {
            stringResource(CommonStrings.action_continue)
        } else {
            stringResource(R.string.screen_onboarding_sign_in_to, defaultAccountProvider.friendlyServerName())
        },
        onPrimaryClick = {
            if (defaultAccountProvider == null) {
                onSignIn(state.mustChooseAccountProvider)
            } else {
                state.eventSink(OnBoardingEvent.OnSignIn(defaultAccountProvider))
            }
        },
        primaryModifier = if (defaultAccountProvider == null) Modifier.testTag(TestTags.onBoardingSignIn) else Modifier,
        primaryLoading = defaultAccountProvider != null && isLoading,
        primaryEnabled = defaultAccountProvider == null || state.submitEnabled || isLoading,
        createAccountText = stringResource(R.string.screen_onboarding_sign_up),
        onCreateAccount = onCreateAccount.takeIf { state.canCreateAccount },
        versionLine = if (state.canReportBug) {
            stringResource(CommonStrings.common_report_a_problem)
        } else {
            stringResource(R.string.screen_onboarding_app_version, state.version)
        },
        onVersionLineClick = {
            if (state.canReportBug) onReportProblem() else state.eventSink(OnBoardingEvent.OnVersionClick)
        },
        developerOptionsDescription = stringResource(CommonStrings.common_developer_options),
        onDeveloperSettingsClick = onDeveloperSettingsClick.takeIf { state.showDeveloperSettings },
        closeDescription = stringResource(CommonStrings.action_cancel),
        onCloseClick = onBackClick.takeIf { state.showBackButton },
        loginView = loginView,
    )
}
