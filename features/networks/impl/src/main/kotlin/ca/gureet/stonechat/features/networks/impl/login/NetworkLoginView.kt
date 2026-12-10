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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import ca.gureet.stonechat.libraries.stonechatui.securewindow.SecureWindow
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import ca.gureet.stonechat.features.networks.impl.login.web.WebLoginScreen
import ca.gureet.stonechat.features.networks.impl.login.web.WebLoginTestTags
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

    // M12.
    const val FORM = "stonechat-login-form"
    const val SUBMIT = "stonechat-login-submit"
    const val BACK = "stonechat-login-back"
    const val FAILED = "stonechat-login-failed"
    const val TRY_AGAIN = "stonechat-login-try-again"

    fun field(id: String) = "stonechat-login-field-$id"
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
    val title = when {
        state.isReconnect && state.networkName.isEmpty() -> stringResource(R.string.screen_stonechat_login_reconnect_title_generic)
        state.isReconnect -> stringResource(R.string.screen_stonechat_login_reconnect_title, state.networkName)
        state.networkName.isEmpty() -> stringResource(R.string.screen_stonechat_login_title_generic)
        else -> stringResource(R.string.screen_stonechat_login_title, state.networkName)
    }
    if (step is LoginScreenStep.WebLogin) {
        // M15: the web sign-in has its own top bar (a close button that asks first) and its own Back.
        WebLoginScreen(
            title = title,
            step = step,
            onFinish = { state.eventSink(NetworkLoginEvent.FinishWeb(it)) },
            onLeave = onBackClick,
            onTryAgain = { state.eventSink(NetworkLoginEvent.Retry) },
            modifier = modifier,
        )
        return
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
        if (step is LoginScreenStep.Form) {
            // M12: the form scrolls by itself and pins its button above the keyboard.
            LoginFormView(
                step = step,
                networkName = state.networkName,
                canChooseAnotherFlow = state.canChooseAnotherFlow,
                onSubmit = { state.eventSink(NetworkLoginEvent.SubmitForm(it)) },
                onGoBack = { state.eventSink(NetworkLoginEvent.GoBackOneStep) },
                onChooseAnotherFlow = { state.eventSink(NetworkLoginEvent.ChooseAnotherFlow) },
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding(),
            )
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            when (step) {
                // Drawn above.
                is LoginScreenStep.Form, is LoginScreenStep.WebLogin -> Unit
                is LoginScreenStep.WebRefused -> Message(
                    title = stringResource(R.string.screen_stonechat_web_refused_title),
                    body = stringResource(step.reason.bodyRes()),
                    isError = true,
                    modifier = Modifier.stonechatTestTag(WebLoginTestTags.REFUSAL),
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
                LoginScreenStep.ChooseFlow -> ChooseFlow(state)
                LoginScreenStep.Starting -> Centered { CircularProgressIndicator() }
                is LoginScreenStep.ShowQrCode -> ShowQrCode(state, step)
                is LoginScreenStep.ShowCode -> ShowCode(state, step)
                is LoginScreenStep.Waiting -> WaitingOnly(state, step.instructions)
                is LoginScreenStep.StepNotSupported -> Message(
                    title = stringResource(R.string.screen_stonechat_login_step_not_supported_title),
                    body = stringResource(step.kind.bodyRes()),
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
                    title = step.title(),
                    body = step.describe(state.networkName),
                    detail = step.bridgeMessage?.takeIf { it.isNotBlank() && step.showsBridgeDetail() },
                    isError = true,
                    modifier = Modifier.stonechatTestTag(NetworkLoginTestTags.FAILED),
                ) {
                    if (step.restartsFromFirstStep) {
                        Text(
                            text = stringResource(R.string.screen_stonechat_login_restart_note),
                            style = ElementTheme.typography.fontBodySmRegular,
                            color = ElementTheme.colors.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Button(
                        text = stringResource(R.string.screen_stonechat_action_try_again),
                        onClick = { state.eventSink(NetworkLoginEvent.Retry) },
                        modifier = Modifier.fillMaxWidth().stonechatTestTag(NetworkLoginTestTags.TRY_AGAIN),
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
    /** M12: the bridge's own words, under Stonechat's. */
    detail: String? = null,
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
        if (detail != null) {
            Text(
                text = stringResource(R.string.screen_stonechat_login_error_bridge, detail),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(8.dp))
        actions()
    }
}

/** M12: the heading of a failure. M4's reasons keep M4's heading. */
@Composable
private fun LoginScreenStep.Failed.title(): String = stringResource(
    when (reason) {
        LoginFailureReason.CANNOT_REACH, LoginFailureReason.SIGN_IN_REFUSED, LoginFailureReason.NOT_ALLOWED,
        LoginFailureReason.NOT_SUPPORTED -> R.string.screen_stonechat_login_failed_title
        LoginFailureReason.EXPIRED -> R.string.screen_stonechat_login_error_ran_out_title
        LoginFailureReason.BRIDGE_ERROR, LoginFailureReason.UNKNOWN -> R.string.screen_stonechat_login_error_generic_title
        LoginFailureReason.WRONG_INPUT -> R.string.screen_stonechat_login_error_wrong_input_title
        LoginFailureReason.ACCOUNT_REFUSED -> R.string.screen_stonechat_login_error_account_title
        LoginFailureReason.RATE_LIMITED -> R.string.screen_stonechat_login_error_rate_limited_title
        LoginFailureReason.BRIDGE_UNSUPPORTED -> R.string.screen_stonechat_login_error_unsupported_title
        LoginFailureReason.BRIDGE_INTERNAL -> R.string.screen_stonechat_login_error_internal_title
        LoginFailureReason.TOO_MANY_LOGINS -> R.string.screen_stonechat_login_error_too_many_logins_title
        LoginFailureReason.ALREADY_FINISHED -> R.string.screen_stonechat_login_error_already_finished_title
        LoginFailureReason.ANSWER_LOST -> R.string.screen_stonechat_login_error_answer_lost_title
    }
)

@Composable
private fun LoginScreenStep.Failed.describe(networkName: String): String = when (reason) {
    LoginFailureReason.CANNOT_REACH -> stringResource(R.string.screen_stonechat_error_cannot_reach)
    LoginFailureReason.SIGN_IN_REFUSED -> stringResource(R.string.screen_stonechat_error_sign_in_refused)
    LoginFailureReason.NOT_ALLOWED -> stringResource(R.string.screen_stonechat_error_not_allowed)
    LoginFailureReason.EXPIRED -> stringResource(R.string.screen_stonechat_login_error_ran_out_body)
    LoginFailureReason.NOT_SUPPORTED -> stringResource(R.string.screen_stonechat_login_step_not_supported_body)
    LoginFailureReason.BRIDGE_ERROR, LoginFailureReason.UNKNOWN -> stringResource(R.string.screen_stonechat_login_error_generic_body)
    LoginFailureReason.WRONG_INPUT -> stringResource(R.string.screen_stonechat_login_error_wrong_input_body)
    LoginFailureReason.ACCOUNT_REFUSED -> networkName.withName(
        R.string.screen_stonechat_login_error_account_body,
        R.string.screen_stonechat_login_error_account_body_generic,
    )
    LoginFailureReason.RATE_LIMITED -> networkName.withName(
        R.string.screen_stonechat_login_error_rate_limited_body,
        R.string.screen_stonechat_login_error_rate_limited_body_generic,
    )
    LoginFailureReason.BRIDGE_UNSUPPORTED -> stringResource(R.string.screen_stonechat_login_error_unsupported_body)
    LoginFailureReason.BRIDGE_INTERNAL -> stringResource(R.string.screen_stonechat_login_error_internal_body)
    LoginFailureReason.TOO_MANY_LOGINS -> networkName.withName(
        R.string.screen_stonechat_login_error_too_many_logins_body,
        R.string.screen_stonechat_login_error_too_many_logins_body_generic,
    )
    LoginFailureReason.ALREADY_FINISHED -> stringResource(R.string.screen_stonechat_login_error_already_finished_body)
    LoginFailureReason.ANSWER_LOST -> stringResource(R.string.screen_stonechat_login_error_answer_lost_body)
}

/** The bridge's own text is shown for the bridge's errors, not for the ones Stonechat words fully itself. */
private fun LoginScreenStep.Failed.showsBridgeDetail(): Boolean = when (reason) {
    LoginFailureReason.BRIDGE_ERROR, LoginFailureReason.WRONG_INPUT, LoginFailureReason.ACCOUNT_REFUSED,
    LoginFailureReason.RATE_LIMITED, LoginFailureReason.BRIDGE_UNSUPPORTED, LoginFailureReason.BRIDGE_INTERNAL,
    LoginFailureReason.TOO_MANY_LOGINS -> true
    LoginFailureReason.CANNOT_REACH, LoginFailureReason.SIGN_IN_REFUSED, LoginFailureReason.NOT_ALLOWED, LoginFailureReason.EXPIRED,
    LoginFailureReason.NOT_SUPPORTED, LoginFailureReason.UNKNOWN, LoginFailureReason.ALREADY_FINISHED, LoginFailureReason.ANSWER_LOST -> false
}

@Composable
private fun String.withName(named: Int, generic: Int): String = if (isEmpty()) stringResource(generic) else stringResource(named, this)

private fun WebRefusalReason.bodyRes(): Int = when (this) {
    WebRefusalReason.NO_FIELDS -> R.string.screen_stonechat_web_refused_no_fields
    WebRefusalReason.URL_BLOCKED -> R.string.screen_stonechat_web_refused_url
    WebRefusalReason.SOURCES_NOT_COLLECTABLE -> R.string.screen_stonechat_web_refused_sources
    WebRefusalReason.JS_REQUIRED_UNSUPPORTED -> R.string.screen_stonechat_web_refused_js
}

private fun UnsupportedStepKind.bodyRes(): Int = when (this) {
    UnsupportedStepKind.COOKIES -> R.string.screen_stonechat_login_step_cookies_body
    UnsupportedStepKind.WEBAUTHN -> R.string.screen_stonechat_login_step_webauthn_body
    UnsupportedStepKind.CLIENT_HTTP -> R.string.screen_stonechat_login_step_client_http_body
    UnsupportedStepKind.UNKNOWN -> R.string.screen_stonechat_login_step_unknown_body
}

/** True from the start of a login until it ends: the steps that show, or are about to show, a QR code or a code. */
internal fun LoginScreenStep.mayShowSecret(): Boolean = when (this) {
    // M12: the whole form, not only its password fields: a phone number and a code are as private.
    // M15: the web sign-in page holds the person's session for its whole life.
    LoginScreenStep.Starting, is LoginScreenStep.ShowQrCode, is LoginScreenStep.ShowCode, is LoginScreenStep.Waiting, is LoginScreenStep.Form,
    is LoginScreenStep.WebLogin -> true
    LoginScreenStep.ChooseFlow, is LoginScreenStep.StepNotSupported, is LoginScreenStep.WebRefused, LoginScreenStep.Connected, is LoginScreenStep.Failed,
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
