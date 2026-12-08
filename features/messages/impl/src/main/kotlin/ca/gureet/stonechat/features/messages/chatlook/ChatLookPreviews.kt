/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.chatlook

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.SharedHistoryIcon
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.MessageEventBubble
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.bubble.aBubbleState
import io.element.android.features.messages.impl.topbars.MessagesViewTopBar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.anAvatarData
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.preview.ROOM_NAME
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.textcomposer.TextComposer
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.textcomposer.model.aTextEditorStateMarkdown
import io.element.android.wysiwyg.display.TextDisplay
import kotlinx.collections.immutable.persistentListOf

/** 0 a group on a network, 1 a direct chat on a network, 2 a chat outside every network (Element's look). */
internal class ChatNetworkLabelProvider : PreviewParameterProvider<ChatNetworkLabel?> {
    override val values: Sequence<ChatNetworkLabel?>
        get() = sequenceOf(
            ChatNetworkLabel(networkName = "WhatsApp", peopleCount = 4),
            ChatNetworkLabel(networkName = "WhatsApp", peopleCount = null),
            null,
        )
}

@PreviewsDayNight
@Composable
internal fun StonechatChatTopBarPreview(@PreviewParameter(ChatNetworkLabelProvider::class) label: ChatNetworkLabel?) = ElementPreview {
    MessagesViewTopBar(
        roomName = ROOM_NAME,
        roomAvatar = anAvatarData(name = ROOM_NAME, size = AvatarSize.TimelineRoom),
        isTombstoned = false,
        heroes = persistentListOf(),
        dmUserIdentityState = null,
        sharedHistoryIcon = SharedHistoryIcon.NONE,
        dmUserStatus = null,
        onRoomDetailsClick = {},
        onBackClick = {},
        subtitle = label?.subtitle(),
        menuActions = {},
    )
}

@PreviewsDayNight
@Composable
internal fun StonechatChatComposerPreview(@PreviewParameter(ChatNetworkLabelProvider::class) label: ChatNetworkLabel?) = ElementPreview {
    Box(modifier = Modifier.height(72.dp)) {
        TextComposer(
            state = aTextEditorStateMarkdown(initialText = ""),
            voiceMessageState = VoiceMessageState.Idle,
            composerMode = MessageComposerMode.Normal,
            onRequestFocus = {},
            onSendMessage = {},
            onResetComposerMode = {},
            onAddAttachment = {},
            onDismissTextFormatting = {},
            onVoiceRecorderEvent = {},
            onVoicePlayerEvent = {},
            onSendVoiceMessage = {},
            onDeleteVoiceMessage = {},
            onError = {},
            onTyping = {},
            onReceiveSuggestion = {},
            onSelectRichContent = null,
            resolveMentionDisplay = { _, _ -> TextDisplay.Plain },
            resolveAtRoomMentionDisplay = { TextDisplay.Plain },
            normalModePlaceholder = label?.composerHint(),
        )
    }
}

/** A run of three bubbles each way, as the timeline groups them: first, middle and last of a group, then a lone one. */
@PreviewsDayNight
@Composable
internal fun StonechatChatBubblesPreview() = ElementPreview {
    val positions = listOf(
        TimelineItemGroupPosition.First,
        TimelineItemGroupPosition.Middle,
        TimelineItemGroupPosition.Last,
        TimelineItemGroupPosition.None,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(false, true).forEach { isMine ->
            positions.forEach { position ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    MessageEventBubble(
                        state = aBubbleState(
                            groupPosition = position,
                            isMine = isMine,
                            timelineRoomInfo = aTimelineRoomInfo(isDm = true),
                        ),
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                        onLongClick = {},
                    ) {
                        Text(
                            text = if (isMine) "On my way" else "Are you coming tonight?",
                            style = ElementTheme.typography.fontBodyLgRegular,
                            color = ElementTheme.colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
