/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import ca.gureet.stonechat.features.push.api.PushProblem
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.impl.R
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Switch
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.OnLifecycleEvent

/**
 * M14: the Delivery card at the top of Element's Notifications screen: how notifications arrive, through which gateway (host
 * only), the test and "Check again" buttons ("Set up" when not set up), and "Never use the public gateway".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PushDeliveryCardView(
    state: PushSetupState,
    onSetUpClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) state.eventSink(PushSetupEvent.Refresh)
    }
    val status = state.status
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(ElementTheme.colors.bgSubtleSecondary)
            .stonechatPushTestTag(StonechatPushTestTag.CARD)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.stonechat_push_delivery_title),
            style = ElementTheme.typography.fontBodySmMedium,
            color = ElementTheme.colors.textSecondary,
        )
        Text(
            text = status.headline(),
            style = ElementTheme.typography.fontBodyLgMedium,
            color = if (status is PushStatus.Problem) ElementTheme.colors.textCriticalPrimary else ElementTheme.colors.textPrimary,
            modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.CARD_STATUS),
        )
        (status as? PushStatus.Active)?.gateway?.let { gateway ->
            Text(
                text = gateway.text(),
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
        val distributor = state.distributor
        if (status is PushStatus.Active && state.distributorBatteryRestricted && distributor != null) {
            Text(
                text = stringResource(R.string.stonechat_push_battery_advice, distributor.name),
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
        FlowRow(
            modifier = Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (status.offersSetUp()) {
                OutlinedButton(
                    text = stringResource(R.string.stonechat_push_set_up_action),
                    onClick = onSetUpClick,
                    size = ButtonSize.Small,
                    modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.CARD_SET_UP),
                )
            }
            if (status is PushStatus.Active) {
                OutlinedButton(
                    text = stringResource(R.string.stonechat_push_test_action),
                    onClick = { state.eventSink(PushSetupEvent.SendTest) },
                    size = ButtonSize.Small,
                    showProgress = state.testResult == PushTestResult.Running,
                    modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.TEST),
                )
            }
            OutlinedButton(
                text = stringResource(R.string.stonechat_push_check_again),
                onClick = { state.eventSink(PushSetupEvent.CheckAgain) },
                size = ButtonSize.Small,
                showProgress = status == PushStatus.Registering,
                modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.CHECK_AGAIN),
            )
            if (status is PushStatus.Active && state.distributorBatteryRestricted && distributor != null) {
                OutlinedButton(
                    text = openActionText(distributor),
                    onClick = { context.openDistributor(distributor.packageName) },
                    size = ButtonSize.Small,
                    modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.OPEN),
                )
            }
        }
        state.testResult.text()?.let { result ->
            Text(
                text = result,
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textPrimary,
            )
            if (state.testResult !is PushTestResult.Running) {
                Text(
                    text = stringResource(R.string.stonechat_push_test_scope),
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.stonechat_push_only_own_title),
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = ElementTheme.colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.stonechat_push_only_own_description),
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            Switch(
                checked = state.onlyOwnGateway,
                onCheckedChange = { state.eventSink(PushSetupEvent.SetOnlyOwnGateway(it)) },
                modifier = Modifier.stonechatPushTestTag(StonechatPushTestTag.ONLY_OWN),
            )
        }
    }
}

/** "Set up" shows while nothing is set up, and for the two problems the setup screen fixes. */
private fun PushStatus.offersSetUp(): Boolean = when (this) {
    PushStatus.NotSetUp -> true
    is PushStatus.Problem -> reason == PushProblem.DistributorRemoved || reason == PushProblem.PermissionDenied
    is PushStatus.Active,
    PushStatus.Registering -> false
}

/** Images 0 to 6: not set up, setting up, own server, public gateway with the battery line, no own gateway, app gone, off. */
@PreviewsDayNight
@Composable
internal fun PushDeliveryCardViewPreview(@PreviewParameter(PushDeliveryCardStateProvider::class) state: PushSetupState) = ElementPreview {
    PushDeliveryCardView(state = state, onSetUpClick = {})
}
