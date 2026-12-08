/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.atomic.atoms.RedIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * The pill at the top of the inbox: "Chats" where M8 puts the search field, and the user's avatar at its right end,
 * which opens Settings. The avatar button keeps Element's test tag `home_screen-settings`.
 */
@Composable
internal fun InboxTopBar(
    currentUser: MatrixUser,
    showAvatarIndicator: Boolean,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(48.dp)
            .clip(CircleShape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(start = 20.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(CommonStrings.common_chats),
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = ElementTheme.typography.fontBodyLgMedium,
            color = ElementTheme.colors.textPrimary,
        )
        AvatarButton(
            currentUser = currentUser,
            showIndicator = showAvatarIndicator,
            onClick = onSettingsClick,
        )
    }
}

@Composable
private fun AvatarButton(
    currentUser: MatrixUser,
    showIndicator: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .testTag(TestTags.homeScreenSettings)
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val avatarData = remember(currentUser) { currentUser.getAvatarData(size = AvatarSize.CurrentUserTopBar) }
        Avatar(
            avatarData = avatarData,
            avatarType = AvatarType.User,
            contentDescription = if (showIndicator) {
                stringResource(CommonStrings.a11y_settings_with_required_action)
            } else {
                stringResource(CommonStrings.common_settings)
            },
        )
        if (showIndicator) {
            RedIndicatorAtom(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
            )
        }
    }
}
