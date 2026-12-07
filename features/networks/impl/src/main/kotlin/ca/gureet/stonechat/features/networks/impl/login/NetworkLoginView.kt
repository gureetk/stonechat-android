/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.gureet.stonechat.features.networks.impl.R
import ca.gureet.stonechat.features.networks.impl.ui.SecureWindow
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.qrcode.QrCodeImage

/** Test tags used by the smoke flows. */
object NetworkLoginTestTags {
    const val QR_CODE = "stonechat-login-qr"
    const val CODE = "stonechat-login-code"
    const val CONNECTED = "stonechat-login-connected"
}

@Composable
fun NetworkLoginView(
    state: NetworkLoginState,
    onBackClick: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val step = state.step
    // A QR code or code on screen is a login secret: no screenshots, blank in recent apps. Set from Starting on, so
    // that the flag has reached the window manager before the first code is drawn.
    SecureWindow(enabled = step.mayShowSecret(), content = step)
    val title = if (state.networkName.isEmpty()) {
        stringResource(R.string.screen_stonechat_login_title_generic)
    } else {
        stringResource(R.string.screen_stonechat_login_title, state.networkName)
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = title,
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            when (step) {
                LoginScreenStep.ChooseFlow -> ChooseFlow(state)
                LoginScreenStep.Starting -> Centered { CircularProgressIndicator() }
                is LoginScreenStep.ShowQrCode -> ShowQrCode(state, step)
                is LoginScreenStep.ShowCode -> ShowCode(state, step)
                is LoginScreenStep.Waiting -> WaitingOnly(state, step.instructions)
                LoginScreenStep.StepNotSupported -> Message(
                    title = stringResource(R.string.screen_stonechat_login_step_not_supported_title),
                    body = stringResource(R.string.screen_stonechat_login_step_not_supported_body),
                    isError = true,
                ) {
                    if (state.canChooseAnotherFlow) {
                        Button(
                            text = stringResource(R.string.screen_stonechat_login_choose_another_way),
                            onClick = { state.eventSink(NetworkLoginEvent.ChooseAnotherFlow) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(text = stringResource(R.string.screen_stonechat_action_close), onClick = onBackClick, modifier = Modifier.fillMaxWidth())
                }
                LoginScreenStep.Connected -> Message(
                    title = if (state.networkName.isEmpty()) {
                        stringResource(R.string.screen_stonechat_login_connected_title_generic)
                    } else {
                        stringResource(R.string.screen_stonechat_login_connected_title, state.networkName)
                    },
                    body = stringResource(R.string.screen_stonechat_login_connected_body),
                    isError = false,
                    modifier = Modifier.stonechatTestTag(NetworkLoginTestTags.CONNECTED),
                ) {
                    Button(text = stringResource(R.string.screen_stonechat_action_done), onClick = onDone, modifier = Modifier.fillMaxWidth())
                }
                is LoginScreenStep.Failed -> Message(
                    title = stringResource(R.string.screen_stonechat_login_failed_title),
                    body = step.describe(),
                    isError = true,
                ) {
                    Button(
                        text = stringResource(R.string.screen_stonechat_action_try_again),
                        onClick = { state.eventSink(NetworkLoginEvent.Retry) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.canChooseAnotherFlow) {
                        TextButton(
                            text = stringResource(R.string.screen_stonechat_login_choose_another_way),
                            onClick = { state.eventSink(NetworkLoginEvent.ChooseAnotherFlow) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                LoginScreenStep.ReconnectLost -> Message(
                    title = stringResource(R.string.screen_stonechat_login_reconnect_lost_title),
                    body = stringResource(R.string.screen_stonechat_login_reconnect_lost_body),
                    isError = true,
                ) {
                    TextButton(text = stringResource(R.string.screen_stonechat_action_close), onClick = onBackClick, modifier = Modifier.fillMaxWidth())
                }
                LoginScreenStep.NoSupportedFlow -> Message(
                    title = stringResource(R.string.screen_stonechat_login_no_flow_title),
                    body = stringResource(R.string.screen_stonechat_login_no_flow_body),
                    isError = true,
                ) {
                    TextButton(text = stringResource(R.string.screen_stonechat_action_close), onClick = onBackClick, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ChooseFlow(state: NetworkLoginState) {
    Text(
        text = stringResource(R.string.screen_stonechat_login_choose_flow),
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    state.flows.forEach { flow ->
        ListItem(
            supportingContent = flow.description?.let { { Text(it) } },
            onClick = { state.eventSink(NetworkLoginEvent.ChooseFlow(flow.id)) },
        ) {
            Text(flow.name)
        }
    }
    WhereDataGoes(state.networkName)
}

@Composable
private fun ShowQrCode(state: NetworkLoginState, step: LoginScreenStep.ShowQrCode) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val qrDescription = if (state.networkName.isEmpty()) {
            stringResource(R.string.screen_stonechat_login_qr_a11y_generic)
        } else {
            stringResource(R.string.screen_stonechat_login_qr_a11y, state.networkName)
        }
        Box(
            modifier = Modifier
                .size(232.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .padding(16.dp)
                .semantics { contentDescription = qrDescription }
                .stonechatTestTag(NetworkLoginTestTags.QR_CODE),
        ) {
            QrCodeImage(data = step.data, modifier = Modifier.fillMaxSize())
        }
        WaitingForPhone()
    }
    Instructions(step.instructions)
    Footnote(stringResource(R.string.screen_stonechat_login_qr_refreshes))
    AnotherWay(state)
    WhereDataGoes(state.networkName)
}

@Composable
private fun ShowCode(state: NetworkLoginState, step: LoginScreenStep.ShowCode) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = step.code,
            style = ElementTheme.typography.fontHeadingLgBold.copy(fontFamily = FontFamily.Monospace, fontSize = 32.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(ElementTheme.colors.bgSubtleSecondary)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .stonechatTestTag(NetworkLoginTestTags.CODE),
        )
        WaitingForPhone()
    }
    Instructions(step.instructions)
    AnotherWay(state)
    WhereDataGoes(state.networkName)
}

@Composable
private fun WaitingOnly(state: NetworkLoginState, instructions: String?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WaitingForPhone()
    }
    Instructions(instructions)
    AnotherWay(state)
    WhereDataGoes(state.networkName)
}

@Composable
private fun WaitingForPhone() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.size(10.dp))
        Text(
            text = stringResource(R.string.screen_stonechat_login_waiting),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun Instructions(text: String?) {
    if (text.isNullOrBlank()) return
    Text(
        text = text,
        style = ElementTheme.typography.fontBodyLgRegular,
        color = ElementTheme.colors.textPrimary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp),
    )
}

@Composable
private fun Footnote(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp),
    )
}

@Composable
private fun AnotherWay(state: NetworkLoginState) {
    if (!state.canChooseAnotherFlow) return
    TextButton(
        text = stringResource(R.string.screen_stonechat_login_choose_another_way),
        onClick = { state.eventSink(NetworkLoginEvent.ChooseAnotherFlow) },
        modifier = Modifier.padding(start = 12.dp, top = 12.dp),
    )
}

@Composable
private fun WhereDataGoes(networkName: String) {
    Footnote(
        if (networkName.isEmpty()) {
            stringResource(R.string.screen_stonechat_login_where_data_goes_generic)
        } else {
            stringResource(R.string.screen_stonechat_login_where_data_goes, networkName)
        }
    )
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun Message(
    title: String,
    body: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (isError) CompoundIcons.ErrorSolid() else CompoundIcons.CheckCircleSolid(),
            contentDescription = null,
            tint = if (isError) ElementTheme.colors.iconCriticalPrimary else ElementTheme.colors.iconSuccessPrimary,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = title,
            style = ElementTheme.typography.fontHeadingSmMedium,
            color = ElementTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        actions()
    }
}

@Composable
private fun LoginScreenStep.Failed.describe(): String = when (reason) {
    LoginFailureReason.CANNOT_REACH -> stringResource(R.string.screen_stonechat_error_cannot_reach)
    LoginFailureReason.SIGN_IN_REFUSED -> stringResource(R.string.screen_stonechat_error_sign_in_refused)
    LoginFailureReason.NOT_ALLOWED -> stringResource(R.string.screen_stonechat_error_not_allowed)
    LoginFailureReason.EXPIRED -> stringResource(R.string.screen_stonechat_login_error_expired)
    LoginFailureReason.NOT_SUPPORTED -> stringResource(R.string.screen_stonechat_login_step_not_supported_body)
    LoginFailureReason.BRIDGE_ERROR -> bridgeMessage?.takeIf { it.isNotBlank() }
        ?.let { stringResource(R.string.screen_stonechat_login_error_bridge, it) }
        ?: stringResource(R.string.screen_stonechat_error_unknown)
    LoginFailureReason.UNKNOWN -> stringResource(R.string.screen_stonechat_error_unknown)
}

/** True from the start of a login until it ends: the steps that show, or are about to show, a QR code or a code. */
internal fun LoginScreenStep.mayShowSecret(): Boolean = when (this) {
    LoginScreenStep.Starting, is LoginScreenStep.ShowQrCode, is LoginScreenStep.ShowCode, is LoginScreenStep.Waiting -> true
    LoginScreenStep.ChooseFlow, LoginScreenStep.StepNotSupported, LoginScreenStep.Connected, is LoginScreenStep.Failed,
    LoginScreenStep.ReconnectLost, LoginScreenStep.NoSupportedFlow -> false
}

@PreviewsDayNight
@Composable
internal fun NetworkLoginViewPreview(@PreviewParameter(NetworkLoginStateProvider::class) state: NetworkLoginState) = ElementPreview {
    NetworkLoginView(
        state = state,
        onBackClick = {},
        onDone = {},
    )
}
