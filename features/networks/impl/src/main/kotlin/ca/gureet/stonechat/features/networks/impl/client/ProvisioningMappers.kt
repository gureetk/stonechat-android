/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.NetworkLogin
import ca.gureet.stonechat.features.networks.api.NetworkLoginFlow
import ca.gureet.stonechat.features.networks.api.RemoteProfile
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId

// Mapping from the wire models to the models the rest of the app uses.

internal fun TextDto.toLocalizedText() = LocalizedText(text = text, key = key, params = params)

internal fun LoginFlowDto.toLoginFlow(): NetworkLoginFlow {
    val missing = requiredClientCapabilities.filter { it !in STONECHAT_CLIENT_CAPABILITIES && it !in NON_BLOCKING_CAPABILITIES }
    return NetworkLoginFlow(
        id = id,
        name = name.toLocalizedText(),
        description = description?.toLocalizedText(),
        requiredCapabilities = requiredClientCapabilities,
        isSupported = missing.isEmpty(),
    )
}

internal fun WhoamiDto.toWhoami() = Whoami(
    networkId = network?.networkId?.takeIf { it.isNotBlank() },
    networkName = network?.displayname?.takeIf { it.isNotBlank() },
    networkUrl = network?.networkUrl?.takeIf { it.isNotBlank() },
    networkIconMxcUrl = network?.networkIcon?.takeIf { it.isNotBlank() },
    beeperBridgeType = network?.beeperBridgeType,
    loginFlows = loginFlows.map { it.toLoginFlow() },
    homeserver = homeserver,
    botUserId = bridgeBot.takeIf { it.isNotBlank() },
    commandPrefix = commandPrefix,
    managementRoomId = managementRoom?.takeIf { it.isNotBlank() },
    logins = logins.map { it.toNetworkLogin() },
)

internal fun WhoamiLoginDto.toNetworkLogin() = NetworkLogin(
    id = id,
    name = name,
    profile = RemoteProfile(
        phone = profile.phone,
        email = profile.email,
        username = profile.username,
        name = profile.name,
        avatarMxcUrl = profile.avatar,
    ),
    state = LoginState.fromStateEvent(state.stateEvent),
    stateMessage = state.message ?: state.error,
    spaceRoomId = spaceRoom?.toRoomIdOrNull(),
)

internal fun LoginStepDto.toLoginStep(): LoginStep {
    val instructions = instructions?.toLocalizedText()
    return when (type) {
        "display_and_wait" -> {
            val content = displayAndWait ?: DisplayAndWaitDto()
            LoginStep.DisplayAndWait(
                loginId = loginId,
                stepId = stepId,
                txnId = txnId,
                instructions = instructions,
                displayType = when (content.type) {
                    "qr" -> DisplayType.QR
                    "emoji" -> DisplayType.EMOJI
                    "code" -> DisplayType.CODE
                    "nothing" -> DisplayType.NOTHING
                    else -> DisplayType.UNKNOWN
                },
                rawDisplayType = content.type,
                data = content.data,
                imageUrl = content.imageUrl,
                canCancel = content.canCancel,
            )
        }
        "user_input" -> {
            val content = userInput ?: UserInputDto()
            LoginStep.UserInput(
                loginId = loginId,
                stepId = stepId,
                txnId = txnId,
                instructions = instructions,
                fields = content.fields.map { it.toInputField() },
                canCancel = content.canCancel,
                attachments = content.attachments.orEmpty().mapNotNull { it?.toLoginAttachment() },
            )
        }
        "cookies" -> {
            val content = cookies ?: CookiesDto()
            LoginStep.Cookies(
                loginId = loginId,
                stepId = stepId,
                txnId = txnId,
                instructions = instructions,
                url = content.url,
                userAgent = content.userAgent?.takeIf { it.isNotEmpty() },
                userAgentHints = content.userAgentHints.filterNotNull(),
                waitForUrlPattern = content.waitForUrlPattern?.takeIf { it.isNotEmpty() },
                extractJs = content.extractJs?.takeIf { it.isNotBlank() },
                initJs = content.initJs?.takeIf { it.isNotBlank() },
                hidden = content.hidden,
                fields = content.fields.mapNotNull { it?.toCookieField() },
                initialCookies = content.initialCookies.mapNotNull { it?.toInitialCookie() },
                jsRequired = content.jsRequired,
            )
        }
        "complete" -> LoginStep.Complete(
            loginId = loginId,
            stepId = stepId,
            txnId = txnId,
            instructions = instructions,
            userLoginId = complete?.userLoginId,
        )
        else -> LoginStep.Unsupported(
            loginId = loginId,
            stepId = stepId,
            txnId = txnId,
            instructions = instructions,
            type = type,
        )
    }
}

private fun InputFieldDto.toInputField() = InputField(
    type = when (type) {
        "username" -> InputFieldType.USERNAME
        "phone_number" -> InputFieldType.PHONE_NUMBER
        "email" -> InputFieldType.EMAIL
        "password" -> InputFieldType.PASSWORD
        "2fa_code" -> InputFieldType.TWO_FACTOR_CODE
        "token" -> InputFieldType.TOKEN
        "url" -> InputFieldType.URL
        "domain" -> InputFieldType.DOMAIN
        "select" -> InputFieldType.SELECT
        "captcha_code" -> InputFieldType.CAPTCHA_CODE
        else -> InputFieldType.UNKNOWN
    },
    rawType = type,
    id = id,
    name = name.toLocalizedText(),
    description = description?.toLocalizedText(),
    placeholder = placeholder?.toLocalizedText(),
    defaultValue = defaultValue,
    optional = optional,
    pattern = pattern,
    minLength = minLength,
    maxLength = maxLength,
    options = options.map { SelectOption(value = it.value, label = it.label.toLocalizedText()) },
    autofillDomain = autofillDomain?.takeIf { it.isNotBlank() },
)

/** An attachment without content is dropped. */
private fun AttachmentDto.toLoginAttachment(): LoginAttachment? {
    val content = content?.takeIf { it.isNotEmpty() } ?: return null
    return LoginAttachment(
        type = type,
        fileName = filename,
        base64Content = content,
        mimeType = info?.mimetype,
        width = info?.w,
        height = info?.h,
        size = info?.size,
    )
}

/** M15: a field with no ID or no sources (the old M3 shape decodes so) is dropped. */
private fun CookieFieldDto.toCookieField(): CookieField? {
    if (id.isBlank()) return null
    val usable = sources.mapNotNull { it?.toCookieSource() }
    if (usable.isEmpty()) return null
    return CookieField(id = id, required = required, sources = usable, pattern = pattern?.takeIf { it.isNotEmpty() })
}

private fun CookieSourceDto.toCookieSource() = CookieSource(
    type = when (type) {
        "cookie" -> CookieSourceType.COOKIE
        "local_storage" -> CookieSourceType.LOCAL_STORAGE
        "request_header" -> CookieSourceType.REQUEST_HEADER
        "request_body" -> CookieSourceType.REQUEST_BODY
        "redirect_url" -> CookieSourceType.REDIRECT_URL
        "special" -> CookieSourceType.SPECIAL
        else -> CookieSourceType.UNKNOWN
    },
    rawType = type,
    name = name,
    requestUrlRegex = requestUrlRegex?.takeIf { it.isNotEmpty() },
    cookieDomain = cookieDomain?.takeIf { it.isNotEmpty() },
)

/** M15: a cookie with no name or domain cannot be set and is dropped. Go's empty path means `/`. */
private fun InitialCookieDto.toInitialCookie(): InitialCookie? {
    if (name.isBlank() || domain.isBlank()) return null
    return InitialCookie(
        name = name,
        value = value,
        domain = domain,
        path = path?.takeIf { it.isNotEmpty() } ?: "/",
        secure = secure,
        httpOnly = httpOnly,
    )
}

/**
 * A bad room or user ID from a bridge or the saved file is dropped. `RoomId` and `UserId` check their format only in
 * debug builds, so the format is checked here too, in every build.
 */
internal fun String.toRoomIdOrNull(): RoomId? =
    takeIf { MatrixPatterns.isRoomId(it) }?.let { runCatching { RoomId(it) }.getOrNull() }

internal fun String.toUserIdOrNull(): UserId? =
    takeIf { MatrixPatterns.isUserId(it) }?.let { runCatching { UserId(it) }.getOrNull() }
