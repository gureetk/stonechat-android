/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.actionlook

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.actionlist.ActionListState
import io.element.android.features.messages.impl.actionlist.ActionListView
import io.element.android.features.messages.impl.actionlist.aTimelineItemActionList
import io.element.android.features.messages.impl.actionlist.anActionListState
import io.element.android.features.messages.impl.crypto.sendfailure.VerifiedUserSendFailure
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.MessageEventBubble
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.bubble.aBubbleState
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.persistentListOf

/** The chat the way it sits behind the action sheet: a few bubbles each way. */
@Composable
private fun FauxChat(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .padding(horizontal = 16.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            false to "Are you coming tonight?",
            true to "On my way",
            false to "Great, see you at eight",
            true to "Should I bring anything?",
            false to "Just yourself",
            true to "Perfect",
        ).forEach { (isMine, text) ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                MessageEventBubble(
                    state = aBubbleState(
                        groupPosition = TimelineItemGroupPosition.None,
                        isMine = isMine,
                        timelineRoomInfo = aTimelineRoomInfo(isDm = true),
                    ),
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                    onLongClick = {},
                ) {
                    Text(
                        text = text,
                        style = ElementTheme.typography.fontBodyLgRegular,
                        color = ElementTheme.colors.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** True: Android 12 and later, the chat is blurred and tinted. False: Android 11 and older, the tint alone. */
internal class BlurSupportedProvider : PreviewParameterProvider<Boolean> {
    override val values: Sequence<Boolean> get() = sequenceOf(true, false)
}

/** The chat behind the sheet, without the sheet, so the softening can be compared with and without the blur. */
@PreviewsDayNight
@Composable
internal fun StonechatActionBackdropPreview(@PreviewParameter(BlurSupportedProvider::class) blurSupported: Boolean) = ElementPreview {
    Box(modifier = Modifier.fillMaxSize()) {
        FauxChat(modifier = if (blurSupported) Modifier.blur(ActionBackdropBlurRadius) else Modifier)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(actionScrimColor(blurSupported)),
        )
    }
}

/** Element's action sheet over the softened chat, with the network line. */
@PreviewsDayNight
@Composable
internal fun StonechatActionSheetPreview(@PreviewParameter(NetworkNameProvider::class) networkName: String?) = ElementPreview {
    Box(modifier = Modifier.fillMaxSize()) {
        FauxChat(modifier = Modifier.actionBackdrop(active = true))
        ActionListView(
            state = anActionListState(
                target = ActionListState.Target.Success(
                    event = aTimelineItemEvent(),
                    sentTimeFull = "January 1, 1970 at 12:00 AM",
                    displayEmojiReactions = true,
                    verifiedUserSendFailure = VerifiedUserSendFailure.None,
                    actions = aTimelineItemActionList(),
                    recentEmojis = persistentListOf("👍️", "👎️", "🔥", "❤️", "👏"),
                ),
            ),
            onSelectAction = { _, _ -> },
            onEmojiReactionClick = { _, _ -> },
            onCustomReactionClick = {},
            onVerifiedUserSendFailureClick = {},
            networkName = networkName,
        )
    }
}

/** 0 a chat on a network (the sheet says "Sent on WhatsApp"), 1 a chat outside every network (no line). */
internal class NetworkNameProvider : PreviewParameterProvider<String?> {
    override val values: Sequence<String?> get() = sequenceOf("WhatsApp", null)
}
