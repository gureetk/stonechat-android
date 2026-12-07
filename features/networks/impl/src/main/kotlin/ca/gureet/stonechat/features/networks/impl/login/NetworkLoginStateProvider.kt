/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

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
            aNetworkLoginState(step = LoginScreenStep.StepNotSupported),
            aNetworkLoginState(step = LoginScreenStep.NoSupportedFlow, flows = persistentListOf()),
            aNetworkLoginState(
                step = LoginScreenStep.ShowQrCode(data = "2@preview-only-not-a-real-code", instructions = A_QR_INSTRUCTION),
                flows = persistentListOf(aLoginFlowItem()),
            ),
            aNetworkLoginState(step = LoginScreenStep.ReconnectLost, flows = persistentListOf(aLoginFlowItem())),
            aNetworkLoginState(step = LoginScreenStep.Connected, networkName = ""),
        )
}

private const val A_QR_INSTRUCTION = "Scan the QR code with the WhatsApp app on your phone: Settings, Linked devices, Link a device."

internal fun aLoginFlowItem(id: String = "qr", name: String = "QR code", description: String? = "Scan a QR code with your phone") =
    LoginFlowItem(id = id, name = name, description = description)

internal fun aNetworkLoginState(
    networkName: String = "WhatsApp",
    flows: ImmutableList<LoginFlowItem> = persistentListOf(
        aLoginFlowItem(),
        aLoginFlowItem(id = "phone", name = "Pairing code", description = "Type a code into your phone instead"),
    ),
    step: LoginScreenStep = LoginScreenStep.ChooseFlow,
    eventSink: (NetworkLoginEvent) -> Unit = {},
) = NetworkLoginState(
    networkName = networkName,
    flows = flows,
    step = step,
    eventSink = eventSink,
)
