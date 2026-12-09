/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.client.LoginAttachment
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorCodes
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorKind
import ca.gureet.stonechat.features.networks.impl.client.SelectOption
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LoginFormTest {
    @Test
    fun `each field type gets its look, and an unknown type is a plain text field`() {
        val kinds = InputFieldType.entries.associateWith { it.toFormFieldKind() }
        assertThat(kinds[InputFieldType.PHONE_NUMBER]).isEqualTo(FormFieldKind.PHONE_NUMBER)
        assertThat(kinds[InputFieldType.TWO_FACTOR_CODE]).isEqualTo(FormFieldKind.CODE)
        assertThat(kinds[InputFieldType.CAPTCHA_CODE]).isEqualTo(FormFieldKind.CAPTCHA)
        assertThat(kinds[InputFieldType.UNKNOWN]).isEqualTo(FormFieldKind.TEXT)
        val password = anInputField("password", InputFieldType.PASSWORD).toFormField(prefill = null)
        assertThat(password.masked).isTrue()
        assertThat(password.secret).isTrue()
        val token = anInputField("token", InputFieldType.TOKEN).toFormField(prefill = null)
        assertThat(token.masked).isTrue()
        val code = anInputField("code", InputFieldType.TWO_FACTOR_CODE).toFormField(prefill = null)
        assertThat(code.masked).isFalse()
        assertThat(code.secret).isTrue()
        val phone = anInputField("phone", InputFieldType.PHONE_NUMBER).toFormField(prefill = null)
        assertThat(phone.secret).isFalse()
        assertThat(phone.masked).isFalse()
    }

    @Test
    fun `a select without options becomes a text field, and an option without a label shows its value`() {
        val empty = anInputField("choice", InputFieldType.SELECT).toFormField(prefill = null)
        assertThat(empty.kind).isEqualTo(FormFieldKind.TEXT)
        val select = anInputField("choice", InputFieldType.SELECT)
            .copy(options = listOf(SelectOption("sms", LocalizedText("")), SelectOption("call", LocalizedText("Phone call"))))
            .toFormField(prefill = null)
        assertThat(select.kind).isEqualTo(FormFieldKind.SELECT)
        assertThat(select.options).containsExactly(FormOption("sms", "sms"), FormOption("call", "Phone call")).inOrder()
    }

    @Test
    fun `the earlier answer wins over the bridge's default, which wins over nothing`() {
        val field = anInputField("phone", InputFieldType.PHONE_NUMBER, defaultValue = "+10000000001")
        assertThat(field.toFormField(prefill = "+10000000002").defaultValue).isEqualTo("+10000000002")
        assertThat(field.toFormField(prefill = null).defaultValue).isEqualTo("+10000000001")
        assertThat(anInputField("x", InputFieldType.USERNAME).toFormField(prefill = null).defaultValue).isEmpty()
    }

    @Test
    fun `the heading follows a single field's type, and several fields say sign in`() {
        assertThat(formHeading(listOf(anInputField("phone", InputFieldType.PHONE_NUMBER)))).isEqualTo(FormHeading.PHONE_NUMBER)
        assertThat(formHeading(listOf(anInputField("code", InputFieldType.TWO_FACTOR_CODE)))).isEqualTo(FormHeading.CODE)
        assertThat(formHeading(listOf(anInputField("p", InputFieldType.PASSWORD)))).isEqualTo(FormHeading.PASSWORD)
        assertThat(formHeading(listOf(anInputField("u", InputFieldType.USERNAME), anInputField("p", InputFieldType.PASSWORD))))
            .isEqualTo(FormHeading.SIGN_IN)
        assertThat(formHeading(emptyList())).isEqualTo(FormHeading.SIGN_IN)
        assertThat(formHeading(listOf(anInputField("x", InputFieldType.UNKNOWN)))).isEqualTo(FormHeading.SIGN_IN)
    }

    @Test
    fun `the form step carries the step's key, back, and the retry note, and its text form only counts fields`() {
        val step = aFormStep(stepId = "code", txnId = "txn-9", canCancel = true, instructions = "Enter the code")
        val form = step.toFormStep(prefill = emptyMap(), submitting = true, restarted = true)
        assertThat(form.formKey).isEqualTo("process-1/code/txn-9")
        assertThat(form.canGoBack).isTrue()
        assertThat(form.submitting).isTrue()
        assertThat(form.prefillNote).isTrue()
        assertThat(form.instructions).isEqualTo("Enter the code")
        assertThat(form.toString()).isEqualTo("Form(fields=1)")
        val filled = aFormStep(fields = listOf(anInputField("phone", InputFieldType.PHONE_NUMBER, defaultValue = "+10000000003")))
            .toFormStep(prefill = emptyMap(), submitting = false, restarted = false)
        assertThat(filled.fields.single().toString()).doesNotContain("+10000000003")
    }

    @Test
    fun `only small png, jpeg and webp attachments are shown`() {
        fun anAttachment(mime: String?, length: Int = 8) = LoginAttachment(
            type = "m.image", fileName = "captcha.png", base64Content = "A".repeat(length), mimeType = mime, width = 10, height = 10, size = 6,
        )
        assertThat(anAttachment("image/png").toFormAttachment()).isNotNull()
        assertThat(anAttachment("image/jpeg").toFormAttachment()).isNotNull()
        assertThat(anAttachment("IMAGE/WEBP").toFormAttachment()?.mimeType).isEqualTo("image/webp")
        assertThat(anAttachment("image/svg+xml").toFormAttachment()).isNull()
        assertThat(anAttachment("application/pdf").toFormAttachment()).isNull()
        assertThat(anAttachment(null).toFormAttachment()).isNull()
        // 1 MiB decoded is 1,398,104 base64 characters at most.
        assertThat(anAttachment("image/png", length = 1_398_100).toFormAttachment()).isNotNull()
        assertThat(anAttachment("image/png", length = 1_398_112).toFormAttachment()).isNull()
        val step = aFormStep().copy(attachments = listOf(anAttachment("image/png"), anAttachment("text/plain")))
        assertThat(step.toFormStep(emptyMap(), submitting = false, restarted = false).attachments).hasSize(1)
        assertThat(anAttachment("image/png").toString()).doesNotContain("AAAA")
    }

    @Test
    fun `the bridge's checks are advice, matched anywhere like Go, and a broken pattern is ignored`() {
        fun aField(pattern: String? = null, min: Int? = null, max: Int? = null) =
            FormField(id = "f", kind = FormFieldKind.TEXT, label = "f", hints = FieldHints(pattern, min, max))
        assertThat(fieldAdvice(aField(min = 4), "abc")).isEqualTo(FieldAdvice.TOO_SHORT)
        assertThat(fieldAdvice(aField(max = 2), "abc")).isEqualTo(FieldAdvice.TOO_LONG)
        assertThat(fieldAdvice(aField(min = 1, max = 3), "abc")).isNull()
        // Go's MatchString finds the pattern anywhere in the value.
        assertThat(fieldAdvice(aField(pattern = "[0-9]+"), "abc123")).isNull()
        assertThat(fieldAdvice(aField(pattern = "^[0-9]+$"), "abc123")).isEqualTo(FieldAdvice.PATTERN)
        assertThat(fieldAdvice(aField(pattern = "(unclosed"), "anything")).isNull()
        // Nothing for an empty value: the button handles that.
        assertThat(fieldAdvice(aField(min = 4), "")).isNull()
    }

    @Test
    fun `continue needs every required field, whatever the hints say`() {
        val fields = listOf(
            FormField(id = "a", kind = FormFieldKind.TEXT, label = "a", hints = FieldHints(minLength = 10)),
            FormField(id = "b", kind = FormFieldKind.TEXT, label = "b", optional = true),
        )
        assertThat(isFormSendable(fields, mapOf("a" to "x"))).isTrue()
        assertThat(isFormSendable(fields, mapOf("a" to ""))).isFalse()
        assertThat(isFormSendable(fields, emptyMap())).isFalse()
        assertThat(isFormSendable(emptyList(), emptyMap())).isTrue()
    }

    @Test
    fun `only the person's identifiers and choices are kept for a retry`() {
        val kept = InputFieldType.entries.filter { it.isKeptForRetry() }
        assertThat(kept).containsExactly(
            InputFieldType.USERNAME, InputFieldType.PHONE_NUMBER, InputFieldType.EMAIL, InputFieldType.SELECT, InputFieldType.URL, InputFieldType.DOMAIN,
        )
    }

    @Test
    fun `errors map by code first, then by kind, then as in M4`() {
        assertThat(BridgeError.ServerError(403, LoginErrorCodes.TOO_MANY_LOGINS, "Maximum number of logins exceeded (1)", LoginErrorKind.USER_ACCOUNT).toLoginFailure())
            .isEqualTo(LoginFailure.TooManyLogins("Maximum number of logins exceeded (1)"))
        assertThat(BridgeError.ServerError(410, LoginErrorCodes.LOGIN_LOST, "lost", LoginErrorKind.INTERNAL).toLoginFailure()).isEqualTo(LoginFailure.LoginLost)
        assertThat(BridgeError.ServerError(410, LoginErrorCodes.LOGIN_ALREADY_FINISHED, "done").toLoginFailure()).isEqualTo(LoginFailure.AlreadyFinished)
        assertThat(BridgeError.ServerError(410, LoginErrorCodes.LOGIN_TIMED_OUT, "late", LoginErrorKind.ABANDONED).toLoginFailure()).isEqualTo(LoginFailure.Expired)
        assertThat(BridgeError.ServerError(500, "M_UNKNOWN", "boom").toLoginFailure()).isEqualTo(LoginFailure.Bridge("boom"))
        assertThat(BridgeError.BadStep("M_BAD_JSON", "bad", LoginErrorKind.USER_INPUT).toLoginFailure())
            .isEqualTo(LoginFailure.Bridge("bad", LoginErrorKind.USER_INPUT))
        assertThat(BridgeError.NotAllowed("no").toLoginFailure()).isEqualTo(LoginFailure.NotAllowed)
        assertThat(BridgeError.NotAllowed("no", LoginErrorKind.USER_ACCOUNT).toLoginFailure()).isEqualTo(LoginFailure.Bridge("no", LoginErrorKind.USER_ACCOUNT))
        assertThat(BridgeError.NotFound("gone").toLoginFailure()).isEqualTo(LoginFailure.Expired)
        assertThat(BridgeError.NotFound("gone", LoginErrorKind.ABANDONED).toLoginFailure()).isEqualTo(LoginFailure.Expired)
        assertThat(BridgeError.Unreachable.toLoginFailure()).isEqualTo(LoginFailure.CannotReach)
        assertThat(BridgeError.Unauthorised.toLoginFailure()).isEqualTo(LoginFailure.SignInRefused)
    }

    @Test
    fun `failures map to the screen's wording by kind, and keep the retry line`() {
        val expected = mapOf(
            LoginErrorKind.USER_INPUT to LoginFailureReason.WRONG_INPUT,
            LoginErrorKind.USER_ACCOUNT to LoginFailureReason.ACCOUNT_REFUSED,
            LoginErrorKind.ABANDONED to LoginFailureReason.EXPIRED,
            LoginErrorKind.REMOTE_LIMIT to LoginFailureReason.RATE_LIMITED,
            LoginErrorKind.UNSUPPORTED to LoginFailureReason.BRIDGE_UNSUPPORTED,
            LoginErrorKind.INTERNAL to LoginFailureReason.BRIDGE_INTERNAL,
            LoginErrorKind.UNKNOWN to LoginFailureReason.BRIDGE_ERROR,
        )
        assertThat(expected.keys).containsExactlyElementsIn(LoginErrorKind.entries)
        for ((kind, reason) in expected) {
            assertThat(LoginProgress.Failed(LoginFailure.Bridge("text", kind), afterFirstStep = true).toScreenStep(false))
                .isEqualTo(LoginScreenStep.Failed(reason, "text", restartsFromFirstStep = true))
        }
        assertThat(LoginProgress.Failed(LoginFailure.LoginLost).toScreenStep(false)).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.EXPIRED))
        assertThat(LoginProgress.Failed(LoginFailure.TooManyLogins("max")).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Failed(LoginFailureReason.TOO_MANY_LOGINS, "max"))
        assertThat(LoginProgress.Failed(LoginFailure.AnswerLost).toScreenStep(false)).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.ANSWER_LOST))
        assertThat(LoginProgress.Failed(LoginFailure.AlreadyFinished).toScreenStep(false)).isEqualTo(LoginScreenStep.Failed(LoginFailureReason.ALREADY_FINISHED))
    }

    @Test
    fun `steps Stonechat cannot run name what is missing`() {
        assertThat(LoginProgress.StepNotSupported("cookies").toScreenStep(false)).isEqualTo(LoginScreenStep.StepNotSupported(UnsupportedStepKind.COOKIES))
        assertThat(LoginProgress.StepNotSupported("webauthn").toScreenStep(false)).isEqualTo(LoginScreenStep.StepNotSupported(UnsupportedStepKind.WEBAUTHN))
        assertThat(LoginProgress.StepNotSupported("client_http").toScreenStep(false))
            .isEqualTo(LoginScreenStep.StepNotSupported(UnsupportedStepKind.CLIENT_HTTP))
        assertThat(LoginProgress.StepNotSupported("telepathy").toScreenStep(false)).isEqualTo(LoginScreenStep.StepNotSupported(UnsupportedStepKind.UNKNOWN))
    }

    @Test
    fun `a form step is shown as a form, and marks the window secure`() {
        val step = LoginProgress.NeedsInput(aFormStep(), prefill = mapOf("phone" to "+10000000004")).toScreenStep(false)
        assertThat(step).isInstanceOf(LoginScreenStep.Form::class.java)
        assertThat((step as LoginScreenStep.Form).fields.single().defaultValue).isEqualTo("+10000000004")
        assertThat(step.mayShowSecret()).isTrue()
    }
}
