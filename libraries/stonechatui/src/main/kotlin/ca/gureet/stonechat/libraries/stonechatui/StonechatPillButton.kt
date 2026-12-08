/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.libraries.stonechatui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Text

/**
 * The main action of a first-run screen in the mockups: a full-width coral pill with dark text. Element's own filled
 * button is near white in the dark theme, which is right for dialogs and wrong for these screens.
 */
@Composable
fun StonechatPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showProgress: Boolean = false,
    fillWidth: Boolean = true,
) {
    val colors = ElementTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled && !showProgress,
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .height(52.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.bgAccentRest,
            contentColor = colors.textOnSolidPrimary,
            // While a sign-in request runs the button stays coral and shows a spinner, as Element's does.
            disabledContainerColor = if (showProgress) colors.bgAccentRest else colors.bgSubtleSecondary,
            disabledContentColor = if (showProgress) colors.textOnSolidPrimary else colors.textDisabled,
        ),
        contentPadding = PaddingValues(horizontal = 28.dp),
    ) {
        if (showProgress) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = colors.textOnSolidPrimary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(text = text, style = ElementTheme.typography.fontBodyLgMedium)
        }
    }
}
