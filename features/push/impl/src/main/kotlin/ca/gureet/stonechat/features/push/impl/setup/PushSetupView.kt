/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.impl.R
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.utils.OnLifecycleEvent
import ca.gureet.stonechat.libraries.stonechatui.StonechatPillButton

/**
 * M14: "Set up notifications". There is no mockup; it keeps to the look of the Networks login screens: Element's preference
 * page, plain rows, and the coral pill for the main action ("Check again"). Four steps, each with a tick when done: allow
 * notifications (Android 13 and later), install ntfy, use your own server (information, no tick), send a test.
 */
@Composable
fun PushSetupView(
    state: PushSetupState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) state.eventSink(PushSetupEvent.Refresh)
    }
    PreferencePage(
        title = stringResource(R.string.stonechat_push_setup_title),
        onBackClick = onBackClick,
        modifier = modifier.stonechatPushTestTag(StonechatPushTestTag.SETUP),
    ) {
        Text(
            text = stringResource(R.string.stonechat_push_setup_intro),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        )
        if (state.showPermissionStep) {
            StepRow(
                done = state.permissionGranted,
                title = stringResource(R.string.stonechat_push_setup_allow_title),
                description = stringResource(R.string.stonechat_push_setup_allow_description),
                action = stringResource(R.string.stonechat_push_setup_allow_action).takeUnless { state.permissionGranted },
                actionTag = StonechatPushTestTag.ALLOW,
                onActionClick = { state.eventSink(PushSetupEvent.AllowNotifications) },
            )
        }
        val distributor = state.distributor
        if (state.distributorChoices.isNotEmpty()) {
            // Audit D2: several notification apps, none chosen. Nothing is registered until the user picks one.
            StepRow(
                done = false,
                title = stringResource(R.string.stonechat_push_setup_choose_title),
                description = stringResource(R.string.stonechat_push_setup_choose_description),
                action = null,
                actionTag = StonechatPushTestTag.CHOOSE,
                onActionClick = {},
                extraActions = state.distributorChoices.map { choice ->
                    choice.name to { state.eventSink(PushSetupEvent.ChooseDistributor(choice.packageName)) }
                },
            )
        } else {
            StepRow(
                done = distributor != null,
                title = when {
                    distributor == null -> stringResource(R.string.stonechat_push_setup_install_title)
                    distributor.isNtfy -> stringResource(R.string.stonechat_push_setup_installed_ntfy)
                    else -> stringResource(R.string.stonechat_push_setup_installed_other, distributor.name)
                },
                description = stringResource(R.string.stonechat_push_setup_install_description),
                action = stringResource(R.string.stonechat_push_setup_install_action).takeIf { distributor == null },
                actionTag = StonechatPushTestTag.GET,
                onActionClick = { context.openNtfyInstallPage() },
            )
        }
        val status = state.status
        StepRow(
            done = null,
            title = stringResource(R.string.stonechat_push_setup_server_title),
            description = (status as? PushStatus.Active)?.gateway?.let { gateway ->
                if (gateway.isNtfyPublicServer) {
                    // Audit S1: ntfy keeps an existing subscription on its old server, so changing the default is not enough.
                    stringResource(R.string.stonechat_push_setup_server_move, gateway.host)
                } else {
                    stringResource(R.string.stonechat_push_setup_server_using, gateway.host)
                }
            } ?: stringResource(R.string.stonechat_push_setup_server_description),
            action = distributor?.let { openActionText(it) },
            actionTag = StonechatPushTestTag.OPEN,
            onActionClick = { distributor?.let { context.openDistributor(it.packageName) } },
        )
        StepRow(
            done = (state.testResult as? PushTestResult.Arrived)?.let { true },
            title = stringResource(R.string.stonechat_push_setup_test_title),
            description = stringResource(R.string.stonechat_push_setup_test_description),
            action = stringResource(R.string.stonechat_push_test_action).takeIf { status is PushStatus.Active },
            actionTag = StonechatPushTestTag.TEST,
            actionInProgress = state.testResult == PushTestResult.Running,
            onActionClick = { state.eventSink(PushSetupEvent.SendTest) },
            result = state.testResult.text(),
        )
        if (status !is PushStatus.Active && status != PushStatus.NotSetUp) {
            Text(
                text = status.headline(),
                style = ElementTheme.typography.fontBodyMdMedium,
                color = if (status is PushStatus.Problem) ElementTheme.colors.textCriticalPrimary else ElementTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StonechatPillButton(
                text = stringResource(R.string.stonechat_push_check_again),
                onClick = { state.eventSink(PushSetupEvent.CheckAgain) },
                showProgress = status == PushStatus.Registering,
                modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.CHECK_AGAIN),
            )
            TextButton(
                text = stringResource(R.string.stonechat_push_not_now),
                onClick = {
                    state.eventSink(PushSetupEvent.NotNow)
                    onBackClick()
                },
                modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.NOT_NOW),
            )
        }
    }
}

@Composable
internal fun openActionText(distributor: DistributorApp): String =
    if (distributor.isNtfy) {
        stringResource(R.string.stonechat_push_setup_open_action)
    } else {
        stringResource(R.string.stonechat_push_setup_open_other_action, distributor.name)
    }

/**
 * One step: a tick when [done] is true, an empty circle when false, nothing when null (an information row). The button sits
 * under the text.
 */
@Composable
private fun StepRow(
    done: Boolean?,
    title: String,
    description: String,
    action: String?,
    actionTag: String,
    onActionClick: () -> Unit,
    actionInProgress: Boolean = false,
    result: String? = null,
    extraActions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when (done) {
                true -> Icon(
                    imageVector = CompoundIcons.CheckCircleSolid(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSuccessPrimary,
                )
                false -> Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(ElementTheme.colors.bgSubtlePrimary)
                )
                null -> Icon(
                    imageVector = CompoundIcons.Info(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary,
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textPrimary,
            )
            Text(
                text = description,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
            )
            if (action != null) {
                OutlinedButton(
                    text = action,
                    onClick = onActionClick,
                    size = ButtonSize.Small,
                    showProgress = actionInProgress,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .stonechatPushTestTag(actionTag),
                )
            }
            extraActions.forEach { (text, onClick) ->
                OutlinedButton(
                    text = text,
                    onClick = onClick,
                    size = ButtonSize.Small,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .stonechatPushTestTag(actionTag),
                )
            }
            if (result != null) {
                Text(
                    text = result,
                    style = ElementTheme.typography.fontBodySmMedium,
                    color = ElementTheme.colors.textPrimary,
                )
            }
        }
    }
}

/**
 * Images 0 to 7: nothing done, permission done, ntfy installed, everything done with a result, test failed, a problem, two apps
 * to choose from, registered through ntfy.sh.
 */
@PreviewsDayNight
@Composable
internal fun PushSetupViewPreview(@PreviewParameter(PushSetupStateProvider::class) state: PushSetupState) = ElementPreview {
    PushSetupView(state = state, onBackClick = {})
}
