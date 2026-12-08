/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.libraries.stonechatui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton

/**
 * The welcome screen of the first account (mockup `SignIn`): the name and tagline, one coral pill and the open source
 * line. Element's sign-in goes on from here (server, then password), so this screen only starts it. Every action is a
 * callback the sign-in screen supplies: this module knows nothing of Element's login code.
 *
 * @param loginView Element's login dialogs and effects. They draw nothing of their own here but must stay composed.
 * @param onSignInWithQrCode the QR button is drawn only when this is set.
 * @param onCreateAccount the create-account button is drawn only when this is set.
 * @param versionLine the small line under the open source line: the version, or "Report a problem".
 */
@Composable
fun StonechatWelcomeView(
    primaryText: String,
    onPrimaryClick: () -> Unit,
    versionLine: String,
    onVersionLineClick: () -> Unit,
    loginView: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    primaryModifier: Modifier = Modifier,
    primaryLoading: Boolean = false,
    primaryEnabled: Boolean = true,
    qrCodeText: String = "",
    onSignInWithQrCode: (() -> Unit)? = null,
    createAccountText: String = "",
    onCreateAccount: (() -> Unit)? = null,
    developerOptionsDescription: String = "",
    onDeveloperSettingsClick: (() -> Unit)? = null,
    closeDescription: String = "",
    onCloseClick: (() -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
        ) {
            Spacer(modifier = Modifier.height(96.dp))
            Text(
                text = stringResource(R.string.stonechat_welcome_title),
                color = ElementTheme.colors.textPrimary,
                style = ElementTheme.typography.fontHeadingXlBold.copy(fontWeight = FontWeight.Medium),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.stonechat_welcome_tagline),
                color = ElementTheme.colors.textSecondary,
                style = ElementTheme.typography.fontBodyLgRegular,
            )
            Spacer(modifier = Modifier.weight(1f))
            StonechatPillButton(
                text = primaryText,
                onClick = onPrimaryClick,
                modifier = primaryModifier,
                enabled = primaryEnabled,
                showProgress = primaryLoading,
            )
            if (onSignInWithQrCode != null) {
                TextButton(text = qrCodeText, onClick = onSignInWithQrCode, modifier = Modifier.fillMaxWidth())
            }
            if (onCreateAccount != null) {
                TextButton(text = createAccountText, onClick = onCreateAccount, modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.stonechat_welcome_open_source),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                color = ElementTheme.colors.textSecondary,
                style = ElementTheme.typography.fontBodySmRegular,
            )
            Text(
                text = versionLine,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onVersionLineClick)
                    .padding(vertical = 8.dp),
                textAlign = TextAlign.Center,
                color = ElementTheme.colors.textSecondary,
                style = ElementTheme.typography.fontBodySmRegular,
            )
        }
        if (onDeveloperSettingsClick != null) {
            IconButton(onClick = onDeveloperSettingsClick, modifier = Modifier.align(Alignment.TopStart)) {
                Icon(imageVector = CompoundIcons.SettingsSolid(), contentDescription = developerOptionsDescription)
            }
        }
        if (onCloseClick != null) {
            IconButton(onClick = onCloseClick, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(imageVector = CompoundIcons.Close(), contentDescription = closeDescription)
            }
        }
        loginView()
    }
}
