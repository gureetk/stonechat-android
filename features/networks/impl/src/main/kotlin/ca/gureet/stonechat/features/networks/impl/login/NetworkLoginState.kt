/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import kotlinx.collections.immutable.ImmutableList

data class NetworkLoginState(
    /** The network's name, for example "WhatsApp". */
    val networkName: String,
    /** The ways to sign in that Stonechat supports, in the bridge's order. */
    val flows: ImmutableList<LoginFlowItem>,
    val step: LoginScreenStep,
    val eventSink: (NetworkLoginEvent) -> Unit,
) {
    /** True when the person can go back to choosing another way to sign in. */
    val canChooseAnotherFlow: Boolean get() = flows.size > 1
}

data class LoginFlowItem(
    val id: String,
    val name: String,
    val description: String?,
)

/** What the login screen shows. QR data and codes are login secrets: they are kept out of `toString`. */
sealed interface LoginScreenStep {
    /** The bridge offers several ways to sign in. */
    data object ChooseFlow : LoginScreenStep

    data object Starting : LoginScreenStep

    /** A QR code to scan with the network's phone app. */
    data class ShowQrCode(val data: String, val instructions: String?) : LoginScreenStep {
        override fun toString() = "ShowQrCode(data=<redacted>)"
    }

    /** A code (or emoji) to type or compare on the phone. */
    data class ShowCode(val code: String, val instructions: String?) : LoginScreenStep {
        override fun toString() = "ShowCode(code=<redacted>)"
    }

    /** Nothing to show, only wait. */
    data class Waiting(val instructions: String?) : LoginScreenStep

    /** The bridge asked for a step Stonechat cannot show yet. */
    data object StepNotSupported : LoginScreenStep

    data object Connected : LoginScreenStep

    data class Failed(val reason: LoginFailureReason, val bridgeMessage: String? = null) : LoginScreenStep

    /**
     * "Sign in again" was open when Android stopped the app. The login to sign in again is kept in memory only (login
     * IDs can be phone numbers), so it is lost: the person starts again from the Networks screen. Starting a new login
     * here instead would add a second account rather than repair the first.
     */
    data object ReconnectLost : LoginScreenStep

    /** The network has no way to sign in that Stonechat supports, or is not known (any more). */
    data object NoSupportedFlow : LoginScreenStep
}

enum class LoginFailureReason { CANNOT_REACH, SIGN_IN_REFUSED, NOT_ALLOWED, EXPIRED, NOT_SUPPORTED, BRIDGE_ERROR, UNKNOWN }

sealed interface NetworkLoginEvent {
    data class ChooseFlow(val flowId: String) : NetworkLoginEvent

    /** Back to the list of ways to sign in. Ends the running login. */
    data object ChooseAnotherFlow : NetworkLoginEvent

    data object Retry : NetworkLoginEvent
}
