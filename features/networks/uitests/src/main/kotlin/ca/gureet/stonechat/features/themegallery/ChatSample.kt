/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.themegallery

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.theme.components.FloatingActionButton
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.floatingDateBadgeBackground
import io.element.android.libraries.designsystem.theme.messageFromMeBackground
import io.element.android.libraries.designsystem.theme.messageFromOtherBackground

/**
 * M6: an incoming and an outgoing bubble, the date chip and a composer with the send button.
 * The real timeline and composer live in features/messages/impl, which this module does not depend on, so the bubbles are drawn
 * with the ColorAliases colours (the ones the real bubbles use) and the composer from design-system parts. Night and Day (M13a).
 */
@Preview(name = "Night", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1f, heightDp = 270)
@Preview(name = "Day", uiMode = Configuration.UI_MODE_NIGHT_NO, fontScale = 1f, heightDp = 270)
@Composable
internal fun ChatSamplePreview() = ElementPreview {
    val colors = ElementTheme.colors
    Column(
        modifier = Modifier
            .background(colors.bgCanvasDefault)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = "Today",
                style = ElementTheme.typography.fontBodySmMedium,
                color = colors.textSecondary,
                modifier = Modifier
                    .background(colors.floatingDateBadgeBackground, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Bubble(text = "Are we still on for tonight?", time = "18:02", fromMe = false)
        Bubble(text = "Yes, see you at 8.", time = "18:03", fromMe = true)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = "",
                onValueChange = {},
                placeholder = "Message",
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            FloatingActionButton(onClick = {}, shape = CircleShape) {
                Icon(imageVector = CompoundIcons.SendSolid(), contentDescription = null)
            }
        }
    }
}

@Composable
private fun Bubble(text: String, time: String, fromMe: Boolean) {
    val colors = ElementTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromMe) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 260.dp)
                .background(
                    if (fromMe) colors.messageFromMeBackground else colors.messageFromOtherBackground,
                    RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(text = text, style = ElementTheme.typography.fontBodyLgRegular, color = colors.textPrimary)
            Text(text = time, style = ElementTheme.typography.fontBodyXsRegular, color = colors.textSecondary)
        }
    }
}
