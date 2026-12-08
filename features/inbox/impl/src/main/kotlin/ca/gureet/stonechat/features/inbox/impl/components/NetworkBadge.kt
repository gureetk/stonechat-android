/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.gureet.stonechat.features.inbox.impl.model.InboxNetwork
import coil3.compose.SubcomposeAsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text

/** The badge's icon, 18 dp as in the mockup. */
val NETWORK_BADGE_SIZE = 18.dp

/** The ring around the icon, in the background colour, so the badge stands out from the avatar under it. */
val NETWORK_BADGE_RING = 2.dp

/**
 * M7: the network badge drawn at an avatar's bottom right. The bridge's icon cropped to a circle, or the network's first
 * letter when the bridge gave no icon or it fails to load. The network's name is its content description, so the
 * screen reader and the smoke test's screen dump can read it.
 *
 * Colours are tokens only (M13 adds a light palette): the ring is [ElementTheme.colors.bgCanvasDefault]; the letter's
 * fill is `borderInteractiveSecondary` (Night value #48484C, the mockup's neutral badge) with `textPrimary` on it.
 * The whole badge is [NETWORK_BADGE_SIZE] plus the ring on each side.
 */
@Composable
fun NetworkBadge(
    network: InboxNetwork,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .semantics { contentDescription = network.name }
            .size(NETWORK_BADGE_SIZE + NETWORK_BADGE_RING * 2)
            .background(color = ElementTheme.colors.bgCanvasDefault, shape = CircleShape)
            .padding(NETWORK_BADGE_RING),
        contentAlignment = Alignment.Center,
    ) {
        val avatarData = remember(network) {
            // The 20 dp size is only the size the image is asked for; it is drawn at 18 dp. AvatarSize has no 18 dp entry,
            // and adding one would be an Element edit.
            AvatarData(id = network.networkId, name = network.name, url = network.iconMxcUrl, size = AvatarSize.OtherAccountItem)
        }
        if (network.iconMxcUrl == null) {
            LetterBadge(letter = avatarData.initialLetter)
        } else {
            SubcomposeAsyncImage(
                model = avatarData,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(NETWORK_BADGE_SIZE)
                    .clip(CircleShape),
                loading = { LetterBadge(letter = avatarData.initialLetter) },
                error = { LetterBadge(letter = avatarData.initialLetter) },
            )
        }
    }
}

@Composable
private fun LetterBadge(letter: String) {
    Box(
        modifier = Modifier
            .size(NETWORK_BADGE_SIZE)
            .background(color = ElementTheme.colors.borderInteractiveSecondary, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            style = ElementTheme.typography.fontBodyXsMedium.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = ElementTheme.colors.textPrimary,
            maxLines = 1,
        )
    }
}

/**
 * The badges at four times their size on a graphite background (`bgSubtleSecondary`), so the ring can be checked: an
 * icon (Element's sample image in previews), a letter, and a long name's letter.
 */
@PreviewsDayNight
@Composable
internal fun NetworkBadgeEnlargedPreview() = ElementPreview {
    Row(
        modifier = Modifier
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        listOf(
            InboxNetwork(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = "mxc://example.org/whatsapp"),
            InboxNetwork(networkId = "signal", name = "Signal", iconMxcUrl = null),
            InboxNetwork(networkId = "longname", name = "A bridge with a long network name", iconMxcUrl = null),
        ).forEach { network ->
            Box(modifier = Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                NetworkBadge(network = network, modifier = Modifier.scale(4f))
            }
        }
    }
}
