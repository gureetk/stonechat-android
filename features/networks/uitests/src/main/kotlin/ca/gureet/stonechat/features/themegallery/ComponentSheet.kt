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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.atomic.atoms.CounterAtom
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.Checkbox
import io.element.android.libraries.designsystem.theme.components.FloatingActionButton
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListSectionHeader
import io.element.android.libraries.designsystem.theme.components.ListSupportingText
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.RadioButton
import io.element.android.libraries.designsystem.theme.components.SearchField
import io.element.android.libraries.designsystem.theme.components.Snackbar
import io.element.android.libraries.designsystem.theme.components.Switch
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.designsystem.theme.components.TextFieldValidity
import io.element.android.libraries.designsystem.theme.components.TopAppBar

/** M6: text styles in the three text colours, with the palette's greys. Built from Element's own components, Night and Day (M13a). */
@Preview(name = "Night", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1f, heightDp = 1450)
@Preview(name = "Day", uiMode = Configuration.UI_MODE_NIGHT_NO, fontScale = 1f, heightDp = 1450)
@Composable
internal fun TextSheetPreview() = ElementPreview {
    val colors = ElementTheme.colors
    val typography = ElementTheme.typography
    val styles: List<Pair<String, TextStyle>> = listOf(
        "HeadingXlBold" to typography.fontHeadingXlBold,
        "HeadingLgBold" to typography.fontHeadingLgBold,
        "HeadingMdBold" to typography.fontHeadingMdBold,
        "HeadingSmMedium" to typography.fontHeadingSmMedium,
        "BodyLgMedium" to typography.fontBodyLgMedium,
        "BodyLgRegular" to typography.fontBodyLgRegular,
        "BodyMdMedium" to typography.fontBodyMdMedium,
        "BodyMdRegular" to typography.fontBodyMdRegular,
        "BodySmMedium" to typography.fontBodySmMedium,
        "BodySmRegular" to typography.fontBodySmRegular,
        "BodyXsMedium" to typography.fontBodyXsMedium,
        "BodyXsRegular" to typography.fontBodyXsRegular,
    )
    Column(
        modifier = Modifier
            .background(colors.bgCanvasDefault)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        styles.forEach { (name, style) ->
            Text(text = "$name primary", style = style, color = colors.textPrimary)
            Text(text = "$name secondary", style = style, color = colors.textSecondary)
            Text(text = "$name tertiary (disabled)", style = style, color = colors.textDisabled)
        }
        Text(text = "Accent text", style = typography.fontBodyLgMedium, color = colors.textActionAccent)
        Text(text = "Signed out. Tap to reconnect.", style = typography.fontBodyLgMedium, color = colors.textWarningPrimary)
        Text(text = "Critical text", style = typography.fontBodyLgMedium, color = colors.textCriticalPrimary)
        Text(text = "Link text", style = typography.fontBodyLgMedium, color = colors.textLinkExternal)
    }
}

/** M6: Element's own controls in the Stonechat palette: buttons, fields, switches, floating buttons, badges. Night and Day (M13a). */
@Preview(name = "Night", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1f, heightDp = 1080)
@Preview(name = "Day", uiMode = Configuration.UI_MODE_NIGHT_NO, fontScale = 1f, heightDp = 1080)
@Composable
internal fun ControlsSheetPreview() = ElementPreview {
    val colors = ElementTheme.colors
    Column(
        modifier = Modifier
            .background(colors.bgCanvasDefault)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label("Buttons: filled, outlined, text, destructive, disabled")
        Button(text = "Filled", onClick = {}, modifier = Modifier.fillMaxWidth())
        OutlinedButton(text = "Outlined", onClick = {}, modifier = Modifier.fillMaxWidth())
        TextButton(text = "Text", onClick = {}, modifier = Modifier.fillMaxWidth())
        Button(text = "Destructive", onClick = {}, destructive = true, modifier = Modifier.fillMaxWidth())
        Button(text = "Disabled", onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth())
        Button(text = "With icon, medium", onClick = {}, size = ButtonSize.Medium, leadingIcon = IconSource.Vector(CompoundIcons.Plus()))
        Label("Text field, search field, invalid field")
        TextField(value = "Some text", onValueChange = {}, label = "Label", supportingText = "Supporting text", modifier = Modifier.fillMaxWidth())
        TextField(
            value = "Wrong",
            onValueChange = {},
            label = "Invalid",
            validity = TextFieldValidity.Invalid,
            supportingText = "This is not valid",
            modifier = Modifier.fillMaxWidth(),
        )
        SearchField(state = rememberTextFieldState(), placeholder = "Search", modifier = Modifier.fillMaxWidth())
        Label("Switch, checkbox, radio: on and off")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = true, onCheckedChange = {})
            Switch(checked = false, onCheckedChange = {})
            Checkbox(checked = true, onCheckedChange = {})
            Checkbox(checked = false, onCheckedChange = {})
            RadioButton(selected = true, onClick = {})
            RadioButton(selected = false, onClick = {})
        }
        Label("Floating buttons and badges")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FloatingActionButton(onClick = {}) {
                Icon(imageVector = CompoundIcons.Compose(), contentDescription = null)
            }
            FloatingActionButton(onClick = {}) {
                Row(modifier = Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = CompoundIcons.Plus(), contentDescription = null)
                    Text(text = "New chat", modifier = Modifier.padding(start = 8.dp), style = ElementTheme.typography.fontBodyLgMedium)
                }
            }
            CounterAtom(count = 3)
            CounterAtom(count = 128)
            UnreadIndicatorAtom(count = null)
        }
        Label("Snackbar and top app bar")
        Snackbar(message = "Message copied")
        TopAppBar(titleStr = "Top app bar")
    }
}

/** M6: list items, section header, avatars. Night and Day (M13a). */
@Preview(name = "Night", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1f, heightDp = 440)
@Preview(name = "Day", uiMode = Configuration.UI_MODE_NIGHT_NO, fontScale = 1f, heightDp = 440)
@Composable
internal fun ListsSheetPreview() = ElementPreview {
    val colors = ElementTheme.colors
    Column(modifier = Modifier.background(colors.bgCanvasDefault)) {
        ListSectionHeader(title = "Section header")
        ListItem(
            content = { Text("List item with icon") },
            supportingContent = { Text("Supporting text") },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Settings())),
            trailingContent = ListItemContent.Switch(checked = true),
        )
        ListItem(
            content = { Text("Counter") },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Chat())),
            trailingContent = ListItemContent.Counter(count = 4),
        )
        ListItem(
            content = { Text("Radio") },
            trailingContent = ListItemContent.RadioButton(selected = true),
        )
        ListItem(
            content = { Text("Disabled item") },
            enabled = false,
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Extensions())),
        )
        ListSupportingText(text = "Supporting text under a section.")
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(AvatarData("@user:example.org", "Alex", size = AvatarSize.RoomListItem), AvatarType.User)
            Avatar(AvatarData("@user2:example.org", "Zoë Longname", size = AvatarSize.RoomListItem), AvatarType.User)
            Avatar(AvatarData("!room:example.org", "Book club", size = AvatarSize.RoomListItem), AvatarType.Room())
            Avatar(AvatarData("!room2:example.org", null, size = AvatarSize.RoomListItem), AvatarType.Space())
        }
    }
}

/** M6: a dialog, rendered through Element's own ConfirmationDialog. Night and Day (M13a). */
@Preview(name = "Night", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1f)
@Preview(name = "Day", uiMode = Configuration.UI_MODE_NIGHT_NO, fontScale = 1f)
@Composable
internal fun DialogSamplePreview() = ElementPreview {
    ConfirmationDialog(
        title = "Dialog title",
        content = "Dialog text in the Stonechat palette.",
        submitText = "Confirm",
        cancelText = "Cancel",
        onSubmitClick = {},
        onDismiss = {},
    )
}

@Composable
private fun Label(text: String) {
    Text(text = text, style = ElementTheme.typography.fontBodySmMedium, color = ElementTheme.colors.textSecondary)
}
