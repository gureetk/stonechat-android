/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.api.LocalizedText
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * M12: recorded answers for each form shape, written from mautrix-go's structs (`bridgev2/login.go` on `main`,
 * 2026-12-08) and the error format of `error.go`. Telegram-, Signal- and WhatsApp-style chains are tested here against
 * these, not against the real bridges.
 */
class LoginStepShapesTest {
    private fun decode(json: String): LoginStep = BridgeJson.decodeFromString(LoginStepDto.serializer(), json).toLoginStep()

    private fun userInput(fields: String, extra: String = "") = """
        {"login_id": "process-1", "type": "user_input", "step_id": "fi.mau.example.step", "txn_id": "bls_1",
         "instructions": {"text": "Instructions"},
         "user_input": {"fields": [$fields]$extra}}
    """.trimIndent()

    @Test
    fun `a phone number step decodes with its hints and autofill domain`() {
        val step = decode(
            userInput(
                """{"type": "phone_number", "id": "phone_number", "name": {"text": "Phone number"},
                   "description": {"text": "Include the country code"}, "placeholder": {"text": "+44 7700 900123"},
                   "autofill_domain": "telegram.org", "pattern": "^\\+[0-9]+$", "min_length": 8, "max_length": 16}"""
            )
        ) as LoginStep.UserInput
        val field = step.fields.single()
        assertThat(field.type).isEqualTo(InputFieldType.PHONE_NUMBER)
        assertThat(field.autofillDomain).isEqualTo("telegram.org")
        assertThat(field.pattern).isEqualTo("^\\+[0-9]+$")
        assertThat(field.minLength).isEqualTo(8)
        assertThat(field.maxLength).isEqualTo(16)
        assertThat(field.placeholder).isEqualTo(LocalizedText("+44 7700 900123"))
        assertThat(step.attachments).isEmpty()
        assertThat(step.canCancel).isFalse()
    }

    @Test
    fun `a code step that can go back decodes`() {
        val step = decode(userInput("""{"type": "2fa_code", "id": "code", "name": {"text": "Code"}}""", extra = """, "can_cancel": true""")) as LoginStep.UserInput
        assertThat(step.fields.single().type).isEqualTo(InputFieldType.TWO_FACTOR_CODE)
        assertThat(step.canCancel).isTrue()
    }

    @Test
    fun `a two-step password step and a token step decode`() {
        val password = decode(userInput("""{"type": "password", "id": "password", "name": {"text": "Password"}, "description": {"text": "Hint: x"}}""")) as LoginStep.UserInput
        assertThat(password.fields.single().type).isEqualTo(InputFieldType.PASSWORD)
        assertThat(password.fields.single().description).isEqualTo(LocalizedText("Hint: x"))
        val token = decode(userInput("""{"type": "token", "id": "token", "name": "Token"}""")) as LoginStep.UserInput
        assertThat(token.fields.single().type).isEqualTo(InputFieldType.TOKEN)
        assertThat(token.fields.single().name).isEqualTo(LocalizedText("Token"))
    }

    @Test
    fun `select options decode from a bare string and from an object`() {
        val step = decode(
            userInput(
                """{"type": "select", "id": "method", "name": {"text": "Method"},
                   "options": ["sms", {"value": "call", "label": {"text": "Phone call"}}, {"value": "app"}]}"""
            )
        ) as LoginStep.UserInput
        assertThat(step.fields.single().options).containsExactly(
            SelectOption("sms", LocalizedText("sms")),
            SelectOption("call", LocalizedText("Phone call")),
            SelectOption("app", LocalizedText("app")),
        ).inOrder()
    }

    @Test
    fun `a captcha step decodes with its picture, and its text form leaves the picture out`() {
        val step = decode(
            userInput(
                """{"type": "captcha_code", "id": "captcha", "name": {"text": "Characters"}}""",
                extra = """, "attachments": [
                    {"type": "m.image", "filename": "captcha.png", "content": "iVBORw0KGgoAAAAN",
                     "info": {"mimetype": "image/png", "w": 96, "h": 32, "size": 12}},
                    {"type": "m.file", "filename": "empty.bin"},
                    null
                ]""",
            )
        ) as LoginStep.UserInput
        assertThat(step.fields.single().type).isEqualTo(InputFieldType.CAPTCHA_CODE)
        val picture = step.attachments.single()
        assertThat(picture.base64Content).isEqualTo("iVBORw0KGgoAAAAN")
        assertThat(picture.mimeType).isEqualTo("image/png")
        assertThat(picture.width).isEqualTo(96)
        assertThat(picture.height).isEqualTo(32)
        assertThat(picture.size).isEqualTo(12)
        assertThat(picture.fileName).isEqualTo("captcha.png")
        assertThat(step.toString()).doesNotContain("iVBOR")
        assertThat(picture.toString()).doesNotContain("iVBOR")
    }

    @Test
    fun `null attachments and an unknown field type decode`() {
        val step = decode(userInput("""{"type": "telepathy", "id": "mind", "name": {"text": "Think"}}""", extra = """, "attachments": null""")) as LoginStep.UserInput
        assertThat(step.attachments).isEmpty()
        assertThat(step.fields.single().type).isEqualTo(InputFieldType.UNKNOWN)
        assertThat(step.fields.single().rawType).isEqualTo("telepathy")
    }

    @Test
    fun `a default value stays out of every text form`() {
        val step = decode(
            userInput("""{"type": "phone_number", "id": "phone", "name": {"text": "Phone"}, "default_value": "+10000000000"}""")
        ) as LoginStep.UserInput
        assertThat(step.fields.single().defaultValue).isEqualTo("+10000000000")
        assertThat(step.toString()).doesNotContain("+10000000000")
        assertThat(step.fields.single().toString()).doesNotContain("+10000000000")
        val dto = BridgeJson.decodeFromString(
            LoginStepDto.serializer(),
            userInput("""{"type": "phone_number", "id": "phone", "name": {"text": "Phone"}, "default_value": "+10000000000"}"""),
        )
        assertThat(dto.toString()).doesNotContain("+10000000000")
    }

    private fun error(json: String, status: Int = 400) = mapBridgeError(status, BridgeJson.decodeFromString(ErrorDto.serializer(), json))

    @Test
    fun `the bridge's error kind is read, and an unknown or odd one does not break the error`() {
        assertThat(error("""{"errcode": "M_UNKNOWN", "error": "Invalid code", "com.beeper.login_error_kind": "user_input"}"""))
            .isEqualTo(BridgeError.ServerError(400, "M_UNKNOWN", "Invalid code", LoginErrorKind.USER_INPUT))
        assertThat(error("""{"errcode": "M_NOT_FOUND", "error": "Login not found", "com.beeper.login_error_kind": "abandoned"}""", 404))
            .isEqualTo(BridgeError.NotFound("Login not found", LoginErrorKind.ABANDONED))
        assertThat(error("""{"errcode": "M_FORBIDDEN", "error": "no", "com.beeper.login_error_kind": "user_account"}""", 403))
            .isEqualTo(BridgeError.NotAllowed("no", LoginErrorKind.USER_ACCOUNT))
        assertThat(error("""{"errcode": "M_BAD_JSON", "error": "bad", "com.beeper.login_error_kind": "remote_limit"}"""))
            .isEqualTo(BridgeError.BadStep("M_BAD_JSON", "bad", LoginErrorKind.REMOTE_LIMIT))
        assertThat(error("""{"errcode": "M_UNKNOWN", "error": "x", "com.beeper.login_error_kind": "solar_flare"}"""))
            .isEqualTo(BridgeError.ServerError(400, "M_UNKNOWN", "x", LoginErrorKind.UNKNOWN))
        assertThat(error("""{"errcode": "M_UNKNOWN", "error": "x", "com.beeper.login_error_kind": 7}"""))
            .isEqualTo(BridgeError.ServerError(400, "M_UNKNOWN", "x", LoginErrorKind.UNKNOWN))
        // The rig's bridge (mautrix-go of 2026-11-24) sends no kind at all.
        assertThat(error("""{"errcode": "M_UNKNOWN", "error": "Internal error in login step"}""", 500))
            .isEqualTo(BridgeError.ServerError(500, "M_UNKNOWN", "Internal error in login step", LoginErrorKind.UNKNOWN))
        assertThat(LoginErrorKind.entries.map { LoginErrorKind.fromWire(it.wire) }).containsExactlyElementsIn(LoginErrorKind.entries).inOrder()
    }

    @Test
    fun `the login error codes keep their code, for the screen to word them`() {
        assertThat(error("""{"errcode": "FI.MAU.BRIDGE.TOO_MANY_LOGINS", "error": "Maximum number of logins exceeded (1)", "com.beeper.login_error_kind": "user_account"}""", 403))
            .isEqualTo(BridgeError.ServerError(403, LoginErrorCodes.TOO_MANY_LOGINS, "Maximum number of logins exceeded (1)", LoginErrorKind.USER_ACCOUNT))
        assertThat(error("""{"errcode": "FI.MAU.BRIDGE.LOGIN_LOST", "error": "lost"}""", 410))
            .isEqualTo(BridgeError.ServerError(410, LoginErrorCodes.LOGIN_LOST, "lost"))
        assertThat(error("""{"errcode": "FI.MAU.BRIDGE.LOGIN_ALREADY_FINISHED", "error": "done"}""", 410))
            .isEqualTo(BridgeError.ServerError(410, LoginErrorCodes.LOGIN_ALREADY_FINISHED, "done"))
    }
}
