/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.impl.login.web.CollectedValues
import ca.gureet.stonechat.features.networks.impl.login.web.WebLoginPage
import kotlinx.collections.immutable.ImmutableList

data class NetworkLoginState(
    /** The network's name, for example "WhatsApp". */
    val networkName: String,
    /** M12: signing in again as an existing login: the title says "Reconnect" instead of "Connect". */
    val isReconnect: Boolean = false,
    /** The ways to sign in that Stonechat supports, in the bridge's order. */
    val flows: ImmutableList<LoginFlowItem>,
    val step: LoginScreenStep,
    /** True when the person can go back to choosing another way to sign in. */
    val canChooseAnotherFlow: Boolean = flows.size > 1,
    val eventSink: (NetworkLoginEvent) -> Unit,
)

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

    /**
     * M12: a form from the bridge. The typed values live in the view only, never here: the presenter sees them only in
     * [NetworkLoginEvent.SubmitForm]. [formKey] changes with every new step, so the view starts each step with fresh
     * fields. [prefillNote] is true for the first step of a run that "Try again" started.
     */
    data class Form(
        val formKey: String,
        val heading: FormHeading,
        val instructions: String?,
        val fields: ImmutableList<FormField>,
        val attachments: ImmutableList<FormAttachment>,
        val canGoBack: Boolean,
        val submitting: Boolean,
        val prefillNote: Boolean,
    ) : LoginScreenStep {
        override fun toString() = "Form(fields=${fields.size})"
    }

    /**
     * M15: the network's sign-in page, in an isolated web view. [submitting] is true while the collected values are on
     * their way to the bridge. [restartNote] is true for the first step of a run that "Try again" started.
     */
    data class WebLogin(
        val page: WebLoginPage,
        val submitting: Boolean,
        val restartNote: Boolean = false,
    ) : LoginScreenStep

    /** M15: a web sign-in Stonechat will not open. One button: Close (and "Choose another way" where there is one). */
    data class WebRefused(val reason: WebRefusalReason) : LoginScreenStep

    /** The bridge asked for a step Stonechat cannot run. M12: [kind] names what is missing. */
    data class StepNotSupported(val kind: UnsupportedStepKind = UnsupportedStepKind.UNKNOWN) : LoginScreenStep

    data object Connected : LoginScreenStep

    /**
     * [bridgeMessage] is the bridge's own text, shown under Stonechat's wording. [restartsFromFirstStep] (M12) is true
     * when the login had gone past its first step: "Try again" then says that it starts from the beginning.
     */
    data class Failed(
        val reason: LoginFailureReason,
        val bridgeMessage: String? = null,
        val restartsFromFirstStep: Boolean = false,
    ) : LoginScreenStep

    /**
     * "Sign in again" was open when Android stopped the app. The login to sign in again is kept in memory only (login
     * IDs can be phone numbers), so it is lost: the person starts again from the Networks screen. Starting a new login
     * here instead would add a second account rather than repair the first.
     */
    data object ReconnectLost : LoginScreenStep

    /** The network has no way to sign in that Stonechat supports, or is not known (any more). */
    data object NoSupportedFlow : LoginScreenStep
}

enum class LoginFailureReason {
    CANNOT_REACH,
    SIGN_IN_REFUSED,
    NOT_ALLOWED,

    /** The sign-in ran out: abandoned, timed out, or lost when the bridge restarted. */
    EXPIRED,
    NOT_SUPPORTED,

    /** The bridge's error, of no kind or a kind this version does not know: "Sign-in failed". */
    BRIDGE_ERROR,
    UNKNOWN,

    // M12, by the bridge's error kind (`com.beeper.login_error_kind`) or code.
    WRONG_INPUT,
    ACCOUNT_REFUSED,
    RATE_LIMITED,
    BRIDGE_UNSUPPORTED,
    BRIDGE_INTERNAL,
    TOO_MANY_LOGINS,
    ALREADY_FINISHED,
    ANSWER_LOST,
}

/** M15: why a web sign-in is not opened (brief, decision 4 and Part 3). */
enum class WebRefusalReason {
    /** The step names no field Stonechat can read (also the old M3 shape). */
    NO_FIELDS,

    /** The login page is not on a secure address (not `https`, an IP address, or not a web address). */
    URL_BLOCKED,

    /** A required value can only come from a request body or a client-specific source. */
    SOURCES_NOT_COLLECTABLE,

    /** The bridge requires its script to run and this phone's web view cannot run it. */
    JS_REQUIRED_UNSUPPORTED,
}

/** M12: steps Stonechat cannot run, each with its own explanation. */
enum class UnsupportedStepKind { COOKIES, WEBAUTHN, CLIENT_HTTP, UNKNOWN }

sealed interface NetworkLoginEvent {
    data class ChooseFlow(val flowId: String) : NetworkLoginEvent

    /** Back to the list of ways to sign in. Ends the running login. */
    data object ChooseAnotherFlow : NetworkLoginEvent

    data object Retry : NetworkLoginEvent

    /** M12: sends the form on screen. The values are login secrets: kept out of `toString`. */
    class SubmitForm(val values: Map<String, String>) : NetworkLoginEvent {
        override fun toString() = "SubmitForm(${values.size} values)"
    }

    /** M12: back one step, where the form allows it. The top bar's back arrow still ends the whole login. */
    data object GoBackOneStep : NetworkLoginEvent

    /** M15: sends what the web sign-in collected ("Done", or the automatic submit). Secrets: see [CollectedValues]. */
    data class FinishWeb(val values: CollectedValues) : NetworkLoginEvent
}
