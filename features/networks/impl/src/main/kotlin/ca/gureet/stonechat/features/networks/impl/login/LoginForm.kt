/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.impl.client.InputField
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.client.LoginAttachment
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

// M12: the UI model of a bridge's `user_input` step, and the pure functions that build and check it.

/** The heading above a form. Stonechat's own words, chosen from the field types: nothing in the app names a network. */
enum class FormHeading { PHONE_NUMBER, CODE, PASSWORD, TOKEN, EMAIL, USERNAME, CAPTCHA, ADDRESS, CHOICE, SIGN_IN }

/** How a field is drawn: its keyboard, masking and autofill hint. Never a reason to refuse a step. */
enum class FormFieldKind { TEXT, USERNAME, EMAIL, PASSWORD, TOKEN, PHONE_NUMBER, CODE, URL, DOMAIN, SELECT, CAPTCHA }

data class FormOption(val value: String, val label: String)

/** The bridge's checks, shown as a quiet hint under the field. They never block sending: the bridge checks again. */
data class FieldHints(val pattern: String? = null, val minLength: Int? = null, val maxLength: Int? = null)

enum class FieldAdvice { TOO_SHORT, TOO_LONG, PATTERN }

/**
 * One field of a form. [secret] marks a login secret (password, token, code, captcha): never kept for "Try again", no
 * autocorrect. [masked] fields are drawn as dots with a show toggle. [defaultValue] is the bridge's default, or the
 * person's own earlier answer on a retry.
 */
data class FormField(
    val id: String,
    val kind: FormFieldKind,
    val label: String,
    val description: String? = null,
    val placeholder: String? = null,
    val optional: Boolean = false,
    val secret: Boolean = false,
    val masked: Boolean = false,
    val options: ImmutableList<FormOption> = persistentListOf(),
    val defaultValue: String = "",
    val hints: FieldHints = FieldHints(),
) {
    override fun toString() = "FormField(id=$id, kind=$kind, optional=$optional, defaultValue=<redacted>)"
}

/** A picture shown above the fields (a captcha). [base64] is the image file. */
data class FormAttachment(val base64: String, val mimeType: String, val width: Int?, val height: Int?) {
    override fun toString() = "FormAttachment(mimeType=$mimeType, content=<${base64.length} chars>)"
}

/** Pictures are shown only in these formats, and only up to [MAX_ATTACHMENT_BYTES]. Anything else is skipped. */
internal val SHOWN_ATTACHMENT_TYPES = setOf("image/png", "image/jpeg", "image/webp")
internal const val MAX_ATTACHMENT_BYTES = 1024L * 1024L

internal fun InputFieldType.toFormFieldKind(): FormFieldKind = when (this) {
    InputFieldType.USERNAME -> FormFieldKind.USERNAME
    InputFieldType.PHONE_NUMBER -> FormFieldKind.PHONE_NUMBER
    InputFieldType.EMAIL -> FormFieldKind.EMAIL
    InputFieldType.PASSWORD -> FormFieldKind.PASSWORD
    InputFieldType.TWO_FACTOR_CODE -> FormFieldKind.CODE
    InputFieldType.TOKEN -> FormFieldKind.TOKEN
    InputFieldType.URL -> FormFieldKind.URL
    InputFieldType.DOMAIN -> FormFieldKind.DOMAIN
    InputFieldType.SELECT -> FormFieldKind.SELECT
    InputFieldType.CAPTCHA_CODE -> FormFieldKind.CAPTCHA
    // A type this version does not know is a plain text field (decision 1 of the brief).
    InputFieldType.UNKNOWN -> FormFieldKind.TEXT
}

internal fun InputField.toFormField(prefill: String?): FormField {
    val kind = type.toFormFieldKind()
    // A select field without options cannot be drawn as a choice: it becomes a text field.
    val shownKind = if (kind == FormFieldKind.SELECT && options.isEmpty()) FormFieldKind.TEXT else kind
    return FormField(
        id = id,
        kind = shownKind,
        label = name.text,
        description = description?.text?.takeIf { it.isNotBlank() },
        placeholder = placeholder?.text?.takeIf { it.isNotBlank() },
        optional = optional,
        secret = type in SECRET_TYPES,
        masked = type == InputFieldType.PASSWORD || type == InputFieldType.TOKEN,
        options = options.map { FormOption(value = it.value, label = it.label.text.ifBlank { it.value }) }.toImmutableList(),
        defaultValue = prefill ?: defaultValue.orEmpty(),
        hints = FieldHints(
            pattern = pattern?.takeIf { it.isNotEmpty() },
            minLength = minLength?.takeIf { it > 0 },
            maxLength = maxLength?.takeIf { it > 0 },
        ),
    )
}

private val SECRET_TYPES = setOf(InputFieldType.PASSWORD, InputFieldType.TOKEN, InputFieldType.TWO_FACTOR_CODE, InputFieldType.CAPTCHA_CODE)

internal fun formHeading(fields: List<InputField>): FormHeading {
    val single = fields.singleOrNull() ?: return FormHeading.SIGN_IN
    return when (single.type) {
        InputFieldType.PHONE_NUMBER -> FormHeading.PHONE_NUMBER
        InputFieldType.TWO_FACTOR_CODE -> FormHeading.CODE
        InputFieldType.PASSWORD -> FormHeading.PASSWORD
        InputFieldType.TOKEN -> FormHeading.TOKEN
        InputFieldType.EMAIL -> FormHeading.EMAIL
        InputFieldType.USERNAME -> FormHeading.USERNAME
        InputFieldType.CAPTCHA_CODE -> FormHeading.CAPTCHA
        InputFieldType.URL, InputFieldType.DOMAIN -> FormHeading.ADDRESS
        InputFieldType.SELECT -> FormHeading.CHOICE
        InputFieldType.UNKNOWN -> FormHeading.SIGN_IN
    }
}

/** An attachment is shown only when it is an image of a known format and small enough. */
internal fun LoginAttachment.toFormAttachment(): FormAttachment? {
    val mime = mimeType?.lowercase()?.substringBefore(';')?.trim() ?: return null
    if (mime !in SHOWN_ATTACHMENT_TYPES) return null
    // Four base64 characters hold three bytes.
    if (base64Content.length / 4L * 3L > MAX_ATTACHMENT_BYTES) return null
    return FormAttachment(base64 = base64Content, mimeType = mime, width = width, height = height)
}

/** Builds the screen's form from the bridge's step. [prefill] is the person's own earlier answers, by field ID. */
internal fun LoginStep.UserInput.toFormStep(
    prefill: Map<String, String>,
    submitting: Boolean,
    restarted: Boolean,
): LoginScreenStep.Form = LoginScreenStep.Form(
    formKey = "$loginId/$stepId/${txnId.orEmpty()}",
    heading = formHeading(fields),
    instructions = instructions?.text?.takeIf { it.isNotBlank() },
    fields = fields.map { it.toFormField(prefill[it.id]) }.toImmutableList(),
    attachments = attachments.mapNotNull { it.toFormAttachment() }.toImmutableList(),
    canGoBack = canCancel,
    submitting = submitting,
    prefillNote = restarted,
)

/**
 * The hint to show under a field, or null. Lengths count characters. The pattern is a Go regular expression, matched
 * anywhere in the value as Go's `regexp.MatchString` does; one that Java cannot compile is ignored. An empty value gets
 * no hint: an empty required field disables the button instead.
 */
internal fun fieldAdvice(field: FormField, value: String): FieldAdvice? {
    if (value.isEmpty() || field.kind == FormFieldKind.SELECT) return null
    val hints = field.hints
    if (hints.minLength != null && value.length < hints.minLength) return FieldAdvice.TOO_SHORT
    if (hints.maxLength != null && value.length > hints.maxLength) return FieldAdvice.TOO_LONG
    val regex = hints.pattern?.let { runCatching { Regex(it) }.getOrNull() }
    if (regex != null && !regex.containsMatchIn(value)) return FieldAdvice.PATTERN
    return null
}

/** Continue is enabled when every required field has a value. Hints never disable it. */
internal fun isFormSendable(fields: List<FormField>, values: Map<String, String>): Boolean =
    fields.all { it.optional || values[it.id].orEmpty().isNotEmpty() }
