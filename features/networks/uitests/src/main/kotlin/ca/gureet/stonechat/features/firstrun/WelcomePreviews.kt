/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.firstrun

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.libraries.stonechatui.StonechatWelcomeView
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight

/** What the welcome screen is given, for the previews. The real screen builds the same from Element's `OnBoardingState`. */
data class WelcomePreviewState(
    val primaryText: String = "Continue",
    val primaryLoading: Boolean = false,
    val showCreateAccount: Boolean = false,
    val showDeveloperAndClose: Boolean = false,
    val versionLine: String = "Version 0.0.0",
)

/** 0 the first start, 1 signing in to the default server (spinner), 2 with the debug and close buttons and Create account. */
class WelcomePreviewStateProvider : PreviewParameterProvider<WelcomePreviewState> {
    override val values: Sequence<WelcomePreviewState>
        get() = sequenceOf(
            WelcomePreviewState(),
            WelcomePreviewState(primaryText = "Sign in to example.org", primaryLoading = true),
            WelcomePreviewState(showCreateAccount = true, showDeveloperAndClose = true),
        )
}

@PreviewsDayNight
@Composable
internal fun StonechatWelcomeViewPreview(@PreviewParameter(WelcomePreviewStateProvider::class) state: WelcomePreviewState) = ElementPreview {
    StonechatWelcomeView(
        primaryText = state.primaryText,
        onPrimaryClick = {},
        primaryLoading = state.primaryLoading,
        versionLine = state.versionLine,
        onVersionLineClick = {},
        loginView = {},
        createAccountText = "Create account",
        onCreateAccount = if (state.showCreateAccount) ({}) else null,
        developerOptionsDescription = "Developer options",
        onDeveloperSettingsClick = if (state.showDeveloperAndClose) ({}) else null,
        closeDescription = "Cancel",
        onCloseClick = if (state.showDeveloperAndClose) ({}) else null,
    )
}
