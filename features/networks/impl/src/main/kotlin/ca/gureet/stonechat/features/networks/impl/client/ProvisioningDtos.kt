/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Wire models of the bridgev2 provisioning API (mautrix-go bridgev2/matrix/provisioning.yaml).
// One set serves v4 and v3: v4 sends texts as {key?, text, params?} objects and select options as {value, label};
// v3 sends plain strings for both. Unknown keys are ignored and missing ones take their defaults.

internal val BridgeJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = false
}

/** A text that decodes from a plain string (v3) or a `LocalizableMessage` object (v4). */
@Serializable(with = TextDtoSerializer::class)
internal data class TextDto(
    val text: String,
    val key: String? = null,
    val params: Map<String, String> = emptyMap(),
)

internal object TextDtoSerializer : KSerializer<TextDto> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ca.gureet.stonechat.TextDto")

    override fun deserialize(decoder: Decoder): TextDto {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        return element.toTextDto()
    }

    override fun serialize(encoder: Encoder, value: TextDto) {
        val obj = buildJsonObject {
            put("text", value.text)
            value.key?.let { put("key", it) }
            if (value.params.isNotEmpty()) {
                put("params", JsonObject(value.params.mapValues { JsonPrimitive(it.value) }))
            }
        }
        (encoder as JsonEncoder).encodeJsonElement(obj)
    }
}

private fun JsonElement.toTextDto(): TextDto = when (this) {
    is JsonPrimitive -> TextDto(text = if (isString) content else "")
    is JsonObject -> TextDto(
        text = (get("text") as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
        key = (get("key") as? JsonPrimitive)?.takeIf { it.isString }?.content,
        params = (get("params") as? JsonObject)?.mapNotNull { (name, value) ->
            when (value) {
                // Strings and numbers as they are, a nested message by its rendered text.
                is JsonPrimitive -> if (value.isString || value.content != "null") name to value.content else null
                is JsonObject -> name to value.toTextDto().text
                else -> null
            }
        }?.toMap().orEmpty(),
    )
    else -> TextDto(text = "")
}

/** A select option that decodes from a plain string (v3) or `{value, label}` (v4). */
@Serializable(with = OptionDtoSerializer::class)
internal data class OptionDto(
    val value: String,
    val label: TextDto,
)

internal object OptionDtoSerializer : KSerializer<OptionDto> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ca.gureet.stonechat.OptionDto")

    override fun deserialize(decoder: Decoder): OptionDto {
        return when (val element = (decoder as JsonDecoder).decodeJsonElement()) {
            is JsonPrimitive -> {
                val value = if (element.isString) element.content else ""
                OptionDto(value = value, label = TextDto(value))
            }
            is JsonObject -> {
                val value = (element["value"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
                val label = element["label"]?.toTextDto()?.takeIf { it.text.isNotEmpty() } ?: TextDto(value)
                OptionDto(value = value, label = label)
            }
            else -> OptionDto(value = "", label = TextDto(""))
        }
    }

    override fun serialize(encoder: Encoder, value: OptionDto) {
        val obj = buildJsonObject {
            put("value", value.value)
            put("label", BridgeJson.encodeToJsonElement(TextDtoSerializer, value.label))
        }
        (encoder as JsonEncoder).encodeJsonElement(obj)
    }
}

@Serializable
internal data class ErrorDto(
    val errcode: String? = null,
    val error: String? = null,
    /**
     * M12: mautrix-go since 2026-12-01 (`RespError.LoginErrorKind`). Absent from older bridges. Read as any JSON value, so
     * that a value of an unexpected shape cannot make the whole error unreadable; see [loginErrorKindText].
     */
    @SerialName("com.beeper.login_error_kind") val loginErrorKind: JsonElement? = null,
) {
    val loginErrorKindText: String?
        get() = (loginErrorKind as? JsonPrimitive)?.takeIf { it.isString }?.content
}

// `network`, `login_flows`, `bridge_bot` and `logins` are required by the API and have no default here:
// a 200 answer without them (a proxy page, a starting bridge) is a malformed answer, not "no logins".
@Serializable
internal data class WhoamiDto(
    val network: BridgeNameDto?,
    @SerialName("login_flows") val loginFlows: List<LoginFlowDto>,
    val homeserver: String? = null,
    @SerialName("bridge_bot") val bridgeBot: String,
    @SerialName("command_prefix") val commandPrefix: String? = null,
    @SerialName("management_room") val managementRoom: String? = null,
    val logins: List<WhoamiLoginDto>,
)

@Serializable
internal data class BridgeNameDto(
    val displayname: String? = null,
    @SerialName("network_url") val networkUrl: String? = null,
    @SerialName("network_icon") val networkIcon: String? = null,
    @SerialName("network_id") val networkId: String? = null,
    @SerialName("beeper_bridge_type") val beeperBridgeType: String? = null,
)

@Serializable
internal data class WhoamiLoginDto(
    val id: String,
    val name: String = "",
    val profile: RemoteProfileDto = RemoteProfileDto(),
    val state: BridgeStateDto = BridgeStateDto(),
    @SerialName("space_room") val spaceRoom: String? = null,
) {
    // Login IDs and names can be phone numbers: never in a text form that might be logged.
    override fun toString() = "WhoamiLoginDto(id=<redacted>, name=<redacted>, state=${state.stateEvent})"
}

@Serializable
internal data class RemoteProfileDto(
    val phone: String? = null,
    val email: String? = null,
    val username: String? = null,
    val name: String? = null,
    val avatar: String? = null,
) {
    override fun toString() = "RemoteProfileDto(<redacted>)"
}

@Serializable
internal data class BridgeStateDto(
    @SerialName("state_event") val stateEvent: String? = null,
    val timestamp: Double? = null,
    val error: String? = null,
    val message: String? = null,
    val reason: String? = null,
)

@Serializable
internal data class LoginFlowsDto(
    // Required: a 200 `{}` from a proxy is a malformed answer, not "no login flows".
    val flows: List<LoginFlowDto>,
)

@Serializable
internal data class LoginFlowDto(
    val id: String,
    val name: TextDto = TextDto(""),
    val description: TextDto? = null,
    @SerialName("required_client_capabilities") val requiredClientCapabilities: List<String> = emptyList(),
)

@Serializable
internal data class LoginIdsDto(
    @SerialName("login_ids") val loginIds: List<String>,
)

@Serializable
internal data class LoginStepDto(
    @SerialName("login_id") val loginId: String,
    val type: String,
    @SerialName("step_id") val stepId: String,
    @SerialName("txn_id") val txnId: String? = null,
    val instructions: TextDto? = null,
    @SerialName("display_and_wait") val displayAndWait: DisplayAndWaitDto? = null,
    @SerialName("user_input") val userInput: UserInputDto? = null,
    val cookies: CookiesDto? = null,
    val complete: CompleteDto? = null,
)

@Serializable
internal data class DisplayAndWaitDto(
    val type: String = "",
    val data: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("can_cancel") val canCancel: Boolean = false,
) {
    // The QR data or code is a login secret.
    override fun toString() = "DisplayAndWaitDto(type=$type, canCancel=$canCancel, data=<redacted>, imageUrl=<redacted>)"
}

@Serializable
internal data class UserInputDto(
    val fields: List<InputFieldDto> = emptyList(),
    @SerialName("can_cancel") val canCancel: Boolean = false,
    // M12. Not `omitempty` in mautrix-go, so it can be null.
    val attachments: List<AttachmentDto?>? = null,
) {
    override fun toString() = "UserInputDto(fields=${fields.size}, canCancel=$canCancel, attachments=${attachments?.size ?: 0})"
}

/** M12: a picture or file shown with a `user_input` step (a captcha, a QR code to scan elsewhere). */
@Serializable
internal data class AttachmentDto(
    val type: String? = null,
    val filename: String? = null,
    /** Base64 (Go encodes `[]byte` that way). */
    val content: String? = null,
    val info: AttachmentInfoDto? = null,
) {
    override fun toString() = "AttachmentDto(type=$type, mimetype=${info?.mimetype}, content=<${content?.length ?: 0} chars>)"
}

@Serializable
internal data class AttachmentInfoDto(
    val mimetype: String? = null,
    val w: Int? = null,
    val h: Int? = null,
    val size: Long? = null,
)

@Serializable
internal data class InputFieldDto(
    val type: String = "",
    val id: String = "",
    val name: TextDto = TextDto(""),
    val description: TextDto? = null,
    val placeholder: TextDto? = null,
    @SerialName("default_value") val defaultValue: String? = null,
    val optional: Boolean = false,
    val pattern: String? = null,
    @SerialName("min_length") val minLength: Int? = null,
    @SerialName("max_length") val maxLength: Int? = null,
    val options: List<OptionDto> = emptyList(),
    // M12.
    @SerialName("autofill_domain") val autofillDomain: String? = null,
) {
    // A default value can be the user's own phone number or username (reconnect).
    override fun toString() = "InputFieldDto(type=$type, id=$id, optional=$optional, defaultValue=${if (defaultValue == null) "null" else "<redacted>"})"
}

/**
 * M15: mautrix-go's `LoginCookiesParams`. `fields` and each field's `sources` have no `omitempty` in Go, so they can be
 * null; null entries are dropped by the mapper. The M3 flat shape (`fields: [{type, name, ...}]`) decodes to fields
 * with no ID and no sources, which the mapper drops: such a step has no fields.
 */
@Serializable
internal data class CookiesDto(
    val url: String = "",
    @SerialName("user_agent") val userAgent: String? = null,
    @SerialName("user_agent_hints") val userAgentHints: List<String?> = emptyList(),
    @SerialName("initial_cookies") val initialCookies: List<InitialCookieDto?> = emptyList(),
    val fields: List<CookieFieldDto?> = emptyList(),
    @SerialName("extract_js") val extractJs: String? = null,
    @SerialName("init_js") val initJs: String? = null,
    @SerialName("wait_for_url_pattern") val waitForUrlPattern: String? = null,
    val hidden: Boolean = false,
    @SerialName("js_required") val jsRequired: Boolean = false,
) {
    // Initial cookies are session secrets; the scripts come from the bridge and are not logged either.
    override fun toString() = "CookiesDto(fields=${fields.size}, initialCookies=${initialCookies.size}, hidden=$hidden, jsRequired=$jsRequired)"
}

@Serializable
internal data class CookieFieldDto(
    val id: String = "",
    val required: Boolean = false,
    val sources: List<CookieSourceDto?> = emptyList(),
    val pattern: String? = null,
)

@Serializable
internal data class CookieSourceDto(
    val type: String = "",
    val name: String = "",
    @SerialName("request_url_regex") val requestUrlRegex: String? = null,
    @SerialName("cookie_domain") val cookieDomain: String? = null,
)

@Serializable
internal data class InitialCookieDto(
    val name: String = "",
    val value: String = "",
    val domain: String = "",
    val path: String? = null,
    val secure: Boolean = false,
    @SerialName("http_only") val httpOnly: Boolean = false,
) {
    override fun toString() = "InitialCookieDto(name=$name, domain=$domain, value=<redacted>)"
}

@Serializable
internal data class CompleteDto(
    @SerialName("user_login_id") val userLoginId: String? = null,
) {
    override fun toString() = "CompleteDto(userLoginId=<redacted>)"
}
