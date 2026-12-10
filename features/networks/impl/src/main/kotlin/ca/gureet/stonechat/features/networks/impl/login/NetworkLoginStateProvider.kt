/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.networks.impl.client.CookieField
import ca.gureet.stonechat.features.networks.impl.client.CookieSource
import ca.gureet.stonechat.features.networks.impl.client.CookieSourceType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import ca.gureet.stonechat.features.networks.impl.login.web.WebFeatures
import ca.gureet.stonechat.features.networks.impl.login.web.WebLoginPage
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

class NetworkLoginStateProvider : PreviewParameterProvider<NetworkLoginState> {
    override val values: Sequence<NetworkLoginState>
        get() = sequenceOf(
            aNetworkLoginState(step = LoginScreenStep.ShowQrCode(data = "2@preview-only-not-a-real-code", instructions = A_QR_INSTRUCTION)),
            aNetworkLoginState(step = LoginScreenStep.ChooseFlow),
            aNetworkLoginState(step = LoginScreenStep.Starting),
            aNetworkLoginState(step = LoginScreenStep.ShowCode(code = "ABCD-EFGH", instructions = "Enter this code on your phone.")),
            aNetworkLoginState(step = LoginScreenStep.Connected),
            aNetworkLoginState(step = LoginScreenStep.Failed(LoginFailureReason.EXPIRED)),
            aNetworkLoginState(step = LoginScreenStep.Failed(LoginFailureReason.BRIDGE_ERROR, bridgeMessage = "Login was rejected")),
            aNetworkLoginState(step = LoginScreenStep.StepNotSupported()),
            aNetworkLoginState(step = LoginScreenStep.NoSupportedFlow, flows = persistentListOf()),
            aNetworkLoginState(
                step = LoginScreenStep.ShowQrCode(data = "2@preview-only-not-a-real-code", instructions = A_QR_INSTRUCTION),
                flows = persistentListOf(aLoginFlowItem()),
            ),
            aNetworkLoginState(step = LoginScreenStep.ReconnectLost, flows = persistentListOf(aLoginFlowItem())),
            aNetworkLoginState(step = LoginScreenStep.Connected, networkName = ""),
            // M12: forms. 12: the mockup (Reconnect Telegram, phone number).
            aNetworkLoginState(networkName = "Telegram", isReconnect = true, flows = persistentListOf(aLoginFlowItem()), step = aPhoneForm()),
            aNetworkLoginState(
                networkName = "Telegram",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.CODE,
                    instructions = "Enter the code Telegram sent to your other devices.",
                    fields = persistentListOf(aFormField(id = "code", kind = FormFieldKind.CODE, label = "Code", secret = true)),
                    canGoBack = true,
                ),
            ),
            aNetworkLoginState(
                networkName = "Dummy",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.SIGN_IN,
                    instructions = null,
                    fields = persistentListOf(
                        aFormField(id = "username", kind = FormFieldKind.USERNAME, label = "Username"),
                        aFormField(id = "password", kind = FormFieldKind.PASSWORD, label = "Password", secret = true, masked = true),
                    ),
                ),
            ),
            // 15: a two-step password, with the bridge's hint, filled in (shown as dots).
            aNetworkLoginState(
                networkName = "Telegram",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.PASSWORD,
                    instructions = "Your account has two-step verification. Enter your cloud password.",
                    fields = persistentListOf(
                        aFormField(
                            id = "password",
                            kind = FormFieldKind.PASSWORD,
                            label = "Password",
                            description = "Hint: the usual one",
                            secret = true,
                            masked = true,
                            defaultValue = "preview-only",
                        ),
                    ),
                ),
            ),
            aNetworkLoginState(
                networkName = "Discord",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.TOKEN,
                    instructions = "Paste the token from the Discord web app.",
                    fields = persistentListOf(aFormField(id = "token", kind = FormFieldKind.TOKEN, label = "Token", secret = true, masked = true)),
                ),
            ),
            aNetworkLoginState(
                networkName = "Signal",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.CHOICE,
                    instructions = "Which device is this?",
                    fields = persistentListOf(
                        aFormField(
                            id = "device",
                            kind = FormFieldKind.SELECT,
                            label = "Device type",
                            options = persistentListOf(FormOption("phone", "Phone"), FormOption("tablet", "Tablet"), FormOption("desktop", "Desktop")),
                            defaultValue = "tablet",
                        ),
                    ),
                ),
            ),
            // 18: a captcha with its picture.
            aNetworkLoginState(
                networkName = "Dummy",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.CAPTCHA,
                    instructions = "The network wants to check that you are a person.",
                    fields = persistentListOf(aFormField(id = "captcha", kind = FormFieldKind.CAPTCHA, label = "Characters", secret = true)),
                    attachments = persistentListOf(FormAttachment(base64 = PREVIEW_CAPTCHA_PNG, mimeType = "image/png", width = 96, height = 32)),
                ),
            ),
            // 19: a value that breaks the bridge's pattern: a quiet hint, and Continue still works.
            aNetworkLoginState(
                networkName = "Telegram",
                flows = persistentListOf(aLoginFlowItem()),
                step = aPhoneForm(
                    field = aFormField(
                        id = "phone",
                        kind = FormFieldKind.PHONE_NUMBER,
                        label = "Phone number",
                        defaultValue = "07700 900123",
                        hints = FieldHints(pattern = "^\\+[0-9 ]+$"),
                    ),
                ),
            ),
            aNetworkLoginState(
                networkName = "Telegram",
                flows = persistentListOf(aLoginFlowItem()),
                step = aPhoneForm(field = aFormField(id = "phone", kind = FormFieldKind.PHONE_NUMBER, label = "Phone number", defaultValue = "+1 555 0100"))
                    .copy(submitting = true),
            ),
            // 21: Back, and a retried run whose phone number is kept.
            aNetworkLoginState(
                networkName = "WhatsApp",
                step = aPhoneForm(field = aFormField(id = "phone", kind = FormFieldKind.PHONE_NUMBER, label = "Phone number", defaultValue = "+1 555 0100"))
                    .copy(canGoBack = true, prefillNote = true, instructions = "WhatsApp will show a pairing code to type on your phone."),
            ),
            // 22 to 31: the failure screens, by the bridge's error kind and code.
            aNetworkLoginState(
                networkName = "Telegram",
                step = LoginScreenStep.Failed(LoginFailureReason.WRONG_INPUT, bridgeMessage = "Invalid code", restartsFromFirstStep = true),
            ),
            aFailedState("Telegram", LoginFailureReason.ACCOUNT_REFUSED, "Account is banned"),
            aFailedState("Telegram", LoginFailureReason.RATE_LIMITED, "FLOOD_WAIT_300"),
            aFailedState("Telegram", LoginFailureReason.EXPIRED),
            aFailedState("Telegram", LoginFailureReason.BRIDGE_UNSUPPORTED, "Unsupported checkpoint"),
            aFailedState("Telegram", LoginFailureReason.BRIDGE_INTERNAL, "Internal error in login step"),
            aFailedState("Telegram", LoginFailureReason.TOO_MANY_LOGINS, "Maximum number of logins exceeded (1)"),
            aFailedState("Dummy", LoginFailureReason.BRIDGE_ERROR, "Internal error in login step"),
            aNetworkLoginState(networkName = "Telegram", step = LoginScreenStep.Failed(LoginFailureReason.ANSWER_LOST, restartsFromFirstStep = true)),
            aFailedState("Telegram", LoginFailureReason.ALREADY_FINISHED),
            aNetworkLoginState(step = LoginScreenStep.StepNotSupported(UnsupportedStepKind.COOKIES)),
            aNetworkLoginState(step = LoginScreenStep.StepNotSupported(UnsupportedStepKind.WEBAUTHN)),
            aNetworkLoginState(step = LoginScreenStep.StepNotSupported(UnsupportedStepKind.CLIENT_HTTP)),
            // 35: a select with more than five options is a dropdown.
            aNetworkLoginState(
                networkName = "Slack",
                flows = persistentListOf(aLoginFlowItem()),
                step = aForm(
                    heading = FormHeading.SIGN_IN,
                    instructions = "Choose your workspace and sign in.",
                    fields = persistentListOf(
                        aFormField(
                            id = "workspace",
                            kind = FormFieldKind.SELECT,
                            label = "Workspace",
                            options = (1..7).map { FormOption("w$it", "Workspace $it") }.toImmutableList(),
                        ),
                        aFormField(id = "email", kind = FormFieldKind.EMAIL, label = "Email", optional = true),
                    ),
                ),
            ),
            // M15: 36 to 39, the web sign-in refusals; 40, the web sign-in itself (the page drawn as a placeholder).
            aNetworkLoginState(networkName = "Messenger", step = LoginScreenStep.WebRefused(WebRefusalReason.SOURCES_NOT_COLLECTABLE)),
            aNetworkLoginState(networkName = "Messenger", step = LoginScreenStep.WebRefused(WebRefusalReason.URL_BLOCKED)),
            aNetworkLoginState(
                networkName = "Messenger",
                flows = persistentListOf(aLoginFlowItem()),
                step = LoginScreenStep.WebRefused(WebRefusalReason.JS_REQUIRED_UNSUPPORTED),
            ),
            aNetworkLoginState(
                networkName = "Messenger",
                flows = persistentListOf(aLoginFlowItem()),
                step = LoginScreenStep.WebRefused(WebRefusalReason.NO_FIELDS),
            ),
            aNetworkLoginState(networkName = "Messenger", flows = persistentListOf(aLoginFlowItem()), step = aWebLogin()),
        )
}

/** M15: a web sign-in step for previews. The page itself cannot be rendered in a preview. */
internal fun aWebLogin(host: String = "www.example.org", submitting: Boolean = false) = LoginScreenStep.WebLogin(
    page = WebLoginPage(
        key = "preview",
        step = LoginStep.Cookies(
            loginId = "preview",
            stepId = "preview",
            txnId = null,
            instructions = null,
            url = "https://$host/login",
            userAgent = null,
            userAgentHints = emptyList(),
            waitForUrlPattern = null,
            extractJs = null,
            initJs = null,
            hidden = false,
            fields = listOf(
                CookieField(
                    id = "session",
                    required = true,
                    sources = listOf(CookieSource(CookieSourceType.COOKIE, "cookie", "session", requestUrlRegex = null, cookieDomain = host)),
                    pattern = null,
                ),
            ),
        ),
        host = host,
        isDebug = false,
        features = WebFeatures.ALL,
    ),
    submitting = submitting,
)

/** A tiny striped PNG, made for the previews only. */
private const val PREVIEW_CAPTCHA_PNG =
    "iVBORw0KGgoAAAANSUhEUgAAAGAAAAAgCAIAAABiouoDAAAAd0lEQVR42u3YQQqAMAwEwD7HJ/pEn+VVCBtEL0En56VN5lBo1lFqL/XnzAIECBAgQIAAfRYIR58BBOgl0BYqHZTy6bI+Xxua1g8gQIAAjQRKb/udAa5j9Pk6xrR+AAECBAjQZCA/L/sg+yDrDkCAAAECBAjQg8wJFNeanlY9/AQAAAAASUVORK5CYII="

internal fun aFormField(
    id: String = "phone",
    kind: FormFieldKind = FormFieldKind.PHONE_NUMBER,
    label: String = "Phone number",
    description: String? = null,
    placeholder: String? = null,
    optional: Boolean = false,
    secret: Boolean = false,
    masked: Boolean = false,
    options: ImmutableList<FormOption> = persistentListOf(),
    defaultValue: String = "",
    hints: FieldHints = FieldHints(),
) = FormField(
    id = id,
    kind = kind,
    label = label,
    description = description,
    placeholder = placeholder,
    optional = optional,
    secret = secret,
    masked = masked,
    options = options,
    defaultValue = defaultValue,
    hints = hints,
)

internal fun aForm(
    heading: FormHeading = FormHeading.PHONE_NUMBER,
    instructions: String? = "Telegram will send a login code to this number.",
    fields: ImmutableList<FormField> = persistentListOf(aFormField()),
    attachments: ImmutableList<FormAttachment> = persistentListOf(),
    canGoBack: Boolean = false,
    submitting: Boolean = false,
    prefillNote: Boolean = false,
) = LoginScreenStep.Form(
    formKey = "preview",
    heading = heading,
    instructions = instructions,
    fields = fields,
    attachments = attachments,
    canGoBack = canGoBack,
    submitting = submitting,
    prefillNote = prefillNote,
)

private fun aFailedState(networkName: String, reason: LoginFailureReason, bridgeMessage: String? = null) =
    aNetworkLoginState(networkName = networkName, step = LoginScreenStep.Failed(reason, bridgeMessage))

private fun aPhoneForm(field: FormField = aFormField(placeholder = "+44 7700 900123")) = aForm(fields = persistentListOf(field))

private const val A_QR_INSTRUCTION = "Scan the QR code with the WhatsApp app on your phone: Settings, Linked devices, Link a device."

internal fun aLoginFlowItem(id: String = "qr", name: String = "QR code", description: String? = "Scan a QR code with your phone") =
    LoginFlowItem(id = id, name = name, description = description)

internal fun aNetworkLoginState(
    networkName: String = "WhatsApp",
    isReconnect: Boolean = false,
    flows: ImmutableList<LoginFlowItem> = persistentListOf(
        aLoginFlowItem(),
        aLoginFlowItem(id = "phone", name = "Pairing code", description = "Type a code into your phone instead"),
    ),
    step: LoginScreenStep = LoginScreenStep.ChooseFlow,
    eventSink: (NetworkLoginEvent) -> Unit = {},
) = NetworkLoginState(
    networkName = networkName,
    isReconnect = isReconnect,
    flows = flows,
    step = step,
    eventSink = eventSink,
)
