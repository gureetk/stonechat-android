/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.api.NetworkLoginFlow
import ca.gureet.stonechat.features.networks.api.NetworkLogin

/** Client capabilities Stonechat has. Empty for now: `webauthn`, `client_http` and `client_websocket` are not supported. */
internal val STONECHAT_CLIENT_CAPABILITIES: Set<String> = emptySet()

/**
 * Capabilities a flow may ask for that do not stop Stonechat from running it. Any other capability Stonechat lacks,
 * including ones added to the API later, marks the flow unsupported.
 */
internal val NON_BLOCKING_CAPABILITIES = setOf("webview_third_party_cookies")

/** What `whoami` says about a bridge and the user's logins on it. */
internal data class Whoami(
    val networkId: String?,
    val networkName: String?,
    val networkUrl: String?,
    val networkIconMxcUrl: String?,
    val beeperBridgeType: String?,
    val loginFlows: List<NetworkLoginFlow>,
    val homeserver: String?,
    val botUserId: String?,
    val commandPrefix: String?,
    val managementRoomId: String?,
    val logins: List<NetworkLogin>,
)

/** One step of a login, as the bridge describes it. */
internal sealed interface LoginStep {
    /** The login process ID, used in the step URLs. */
    val loginId: String
    val stepId: String

    /** Sent back with the step, so a retried call is not applied twice. */
    val txnId: String?
    val instructions: LocalizedText?

    /** Show something (a QR code, emoji, a code, or nothing) and wait. Submitting the step blocks until the bridge has the next step. */
    data class DisplayAndWait(
        override val loginId: String,
        override val stepId: String,
        override val txnId: String?,
        override val instructions: LocalizedText?,
        val displayType: DisplayType,
        val rawDisplayType: String,
        val data: String?,
        val imageUrl: String?,
        val canCancel: Boolean,
    ) : LoginStep {
        // The data is a login secret (a QR code or a pairing code): keep it out of logs.
        override fun toString() = "DisplayAndWait(loginId=$loginId, stepId=$stepId, displayType=$displayType, canCancel=$canCancel, data=<redacted>)"
    }

    /** Ask the user for some fields. Submit a map from field ID to value. */
    data class UserInput(
        override val loginId: String,
        override val stepId: String,
        override val txnId: String?,
        override val instructions: LocalizedText?,
        val fields: List<InputField>,
        val canCancel: Boolean,
        /** M12: pictures and files to show with the fields (a captcha). Only images are shown. */
        val attachments: List<LoginAttachment> = emptyList(),
    ) : LoginStep {
        // Default values can be the user's own phone number, and attachments can be large: counts only.
        override fun toString() =
            "UserInput(loginId=$loginId, stepId=$stepId, fields=${fields.size}, canCancel=$canCancel, attachments=${attachments.size})"
    }

    /** Open a web view and extract cookies and other values. Decoded completely, not run yet. */
    data class Cookies(
        override val loginId: String,
        override val stepId: String,
        override val txnId: String?,
        override val instructions: LocalizedText?,
        val url: String,
        val userAgent: String?,
        val userAgentHints: List<String>,
        val waitForUrlPattern: String?,
        val extractJs: String?,
        val initJs: String?,
        val hidden: Boolean,
        val fields: List<CookieField>,
    ) : LoginStep

    /** The login is done. */
    data class Complete(
        override val loginId: String,
        override val stepId: String,
        override val txnId: String?,
        override val instructions: LocalizedText?,
        val userLoginId: String?,
    ) : LoginStep {
        // A login ID can be a phone number: keep it out of logs.
        override fun toString() = "Complete(loginId=$loginId, stepId=$stepId, userLoginId=<redacted>)"
    }

    /** A step Stonechat cannot run: `client_http`, `webauthn`, or a type it does not know. */
    data class Unsupported(
        override val loginId: String,
        override val stepId: String,
        override val txnId: String?,
        override val instructions: LocalizedText?,
        val type: String,
    ) : LoginStep
}

internal enum class DisplayType { QR, EMOJI, CODE, NOTHING, UNKNOWN }

internal data class InputField(
    val type: InputFieldType,
    val rawType: String,
    val id: String,
    val name: LocalizedText,
    val description: LocalizedText?,
    val placeholder: LocalizedText?,
    val defaultValue: String?,
    val optional: Boolean,
    val pattern: String?,
    val minLength: Int?,
    val maxLength: Int?,
    val options: List<SelectOption>,
    /** M12: the web domain a password manager could match the field to. A hint only. */
    val autofillDomain: String? = null,
) {
    override fun toString() = "InputField(type=$type, id=$id, optional=$optional, defaultValue=${if (defaultValue == null) "null" else "<redacted>"})"
}

internal enum class InputFieldType {
    USERNAME,
    PHONE_NUMBER,
    EMAIL,
    PASSWORD,
    TWO_FACTOR_CODE,
    TOKEN,
    URL,
    DOMAIN,
    SELECT,

    /** M12: the text in a captcha picture. */
    CAPTCHA_CODE,
    UNKNOWN,
}

/** M12: a file shown with a `user_input` step. [base64Content] is the file, as the bridge sent it. */
internal data class LoginAttachment(
    val type: String?,
    val fileName: String?,
    val base64Content: String,
    val mimeType: String?,
    val width: Int?,
    val height: Int?,
    val size: Long?,
) {
    override fun toString() = "LoginAttachment(type=$type, mimeType=$mimeType, content=<${base64Content.length} chars>)"
}

internal data class SelectOption(val value: String, val label: LocalizedText)

internal data class CookieField(
    val type: CookieFieldType,
    val rawType: String,
    val name: String,
    val requestUrlRegex: String?,
    val cookieDomain: String?,
)

internal enum class CookieFieldType { COOKIE, LOCAL_STORAGE, REQUEST_HEADER, REQUEST_BODY, REDIRECT_URL, SPECIAL, UNKNOWN }
