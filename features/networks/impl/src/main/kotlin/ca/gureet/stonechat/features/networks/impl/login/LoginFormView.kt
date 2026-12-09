/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.networks.impl.R
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import ca.gureet.stonechat.libraries.stonechatui.StonechatPillButton
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.RadioButtonListItem
import io.element.android.libraries.designsystem.modifiers.bringIntoViewOnImeVisible
import io.element.android.libraries.designsystem.modifiers.onTabOrEnterKeyFocusNext
import io.element.android.libraries.designsystem.theme.components.DropdownMenu
import io.element.android.libraries.designsystem.theme.components.DropdownMenuItem
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.PasswordVisibilityToggle
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField

/** A select field with more options than this is a dropdown; up to this many are radio rows. */
private const val MAX_RADIO_OPTIONS = 5

/** The longest side a picture from the bridge is decoded at. A larger image is scaled down while it is decoded. */
private const val MAX_PICTURE_SIDE = 1024

/**
 * M12: one form for every `user_input` step, in the layout of the mockup `LoginForm.dc.html`: a heading, the bridge's
 * instructions, the fields, the line about where the answers go, and the Continue pill pinned at the foot (above the
 * keyboard, through the caller's `imePadding`).
 *
 * The typed values live in this composition only: plain `remember`, keyed on the step, never `rememberSaveable`. They
 * reach the presenter only through [onSubmit]. After the app is stopped the screen starts again at its first step.
 */
@Composable
internal fun LoginFormView(
    step: LoginScreenStep.Form,
    networkName: String,
    canChooseAnotherFlow: Boolean,
    onSubmit: (Map<String, String>) -> Unit,
    onGoBack: () -> Unit,
    onChooseAnotherFlow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val values: SnapshotStateMap<String, String> = remember(step.formKey) {
        mutableStateMapOf<String, String>().apply { step.fields.forEach { put(it.id, it.defaultValue) } }
    }
    val sendable = isFormSendable(step.fields, values)
    val enabled = !step.submitting
    fun submit() {
        if (enabled && isFormSendable(step.fields, values)) onSubmit(values.toMap())
    }

    val firstFocus = remember(step.formKey) { FocusRequester() }
    val inPreview = LocalInspectionMode.current
    val firstTextFieldId = step.fields.firstOrNull { it.kind != FormFieldKind.SELECT }?.id
    LaunchedEffect(step.formKey) {
        // The first field takes focus when the step appears. Not in previews, which have no window to focus.
        if (!inPreview && firstTextFieldId != null) runCatching { firstFocus.requestFocus() }
    }
    val lastTextFieldId = step.fields.lastOrNull { it.kind != FormFieldKind.SELECT }?.id

    Column(modifier = modifier.fillMaxSize().stonechatTestTag(NetworkLoginTestTags.FORM)) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
        ) {
            Text(
                text = step.heading.text(),
                style = ElementTheme.typography.fontHeadingMdBold,
                color = ElementTheme.colors.textPrimary,
            )
            step.instructions?.let {
                Text(
                    text = it,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (step.prefillNote) {
                Text(
                    text = stringResource(R.string.screen_stonechat_login_form_restarted),
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            step.attachments.forEach { attachment ->
                AttachmentPicture(attachment, modifier = Modifier.padding(top = 20.dp))
            }
            step.fields.forEach { field ->
                Spacer(Modifier.size(if (field.kind == FormFieldKind.SELECT) 20.dp else 24.dp))
                if (field.kind == FormFieldKind.SELECT) {
                    SelectField(
                        field = field,
                        value = values[field.id].orEmpty(),
                        enabled = enabled,
                        onValueChange = { values[field.id] = it },
                    )
                } else {
                    FormTextField(
                        field = field,
                        value = values[field.id].orEmpty(),
                        enabled = enabled,
                        isLast = field.id == lastTextFieldId,
                        onValueChange = { values[field.id] = it },
                        onDone = ::submit,
                        modifier = if (field.id == firstTextFieldId) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }
            }
            WhereAnswersGo(networkName, modifier = Modifier.padding(top = 20.dp))
            if (step.canGoBack || canChooseAnotherFlow) {
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (step.canGoBack) {
                        TextButton(
                            text = stringResource(R.string.screen_stonechat_login_form_back),
                            onClick = onGoBack,
                            enabled = enabled,
                            modifier = Modifier.stonechatTestTag(NetworkLoginTestTags.BACK),
                        )
                    }
                    if (canChooseAnotherFlow) {
                        TextButton(
                            text = stringResource(R.string.screen_stonechat_login_choose_another_way),
                            onClick = onChooseAnotherFlow,
                            enabled = enabled,
                        )
                    }
                }
            }
        }
        StonechatPillButton(
            text = stringResource(R.string.screen_stonechat_action_continue),
            onClick = ::submit,
            enabled = sendable,
            showProgress = step.submitting,
            modifier = Modifier
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp)
                .stonechatTestTag(NetworkLoginTestTags.SUBMIT),
        )
    }
}

@Composable
private fun FormTextField(
    field: FormField,
    value: String,
    enabled: Boolean,
    isLast: Boolean,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    var visible by remember(field.id) { mutableStateOf(false) }
    // Hidden again while the answer is being sent, as Element's own password field does.
    if (!enabled) visible = false
    val advice = fieldAdvice(field, value)
    val supporting = advice?.text() ?: field.description
    val label = field.label.ifBlank { stringResource(R.string.screen_stonechat_login_form_field_generic) }
    TextField(
        value = value,
        onValueChange = { typed -> onValueChange(typed.filterNot { it == '\n' || it == '\r' }) },
        label = if (field.optional) stringResource(R.string.screen_stonechat_login_form_optional, label) else label,
        placeholder = field.placeholder
            ?: if (field.kind == FormFieldKind.PHONE_NUMBER) stringResource(R.string.screen_stonechat_login_form_phone_hint) else null,
        supportingText = supporting,
        enabled = enabled,
        singleLine = true,
        visualTransformation = if (field.masked && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (field.masked) {
            { PasswordVisibilityToggle(visible = visible, onToggle = { visible = !visible }) }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = field.kind.keyboardType(),
            autoCorrectEnabled = false,
            imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
            onDone = { onDone() },
        ),
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewOnImeVisible()
            .onTabOrEnterKeyFocusNext(focusManager)
            .autofill(field.kind)
            .stonechatTestTag(NetworkLoginTestTags.field(field.id)),
    )
}

private fun FormFieldKind.keyboardType(): KeyboardType = when (this) {
    FormFieldKind.EMAIL -> KeyboardType.Email
    FormFieldKind.PASSWORD, FormFieldKind.TOKEN -> KeyboardType.Password
    FormFieldKind.PHONE_NUMBER -> KeyboardType.Phone
    FormFieldKind.CODE -> KeyboardType.Number
    FormFieldKind.URL, FormFieldKind.DOMAIN -> KeyboardType.Uri
    FormFieldKind.TEXT, FormFieldKind.USERNAME, FormFieldKind.SELECT, FormFieldKind.CAPTCHA -> KeyboardType.Text
}

/** The autofill hint for a password manager or the SMS code service. Only a hint: nothing depends on it. */
private fun Modifier.autofill(kind: FormFieldKind): Modifier {
    val type = when (kind) {
        FormFieldKind.USERNAME -> ContentType.Username
        FormFieldKind.PASSWORD -> ContentType.Password
        FormFieldKind.PHONE_NUMBER -> ContentType.PhoneNumber
        FormFieldKind.EMAIL -> ContentType.EmailAddress
        FormFieldKind.CODE -> ContentType.SmsOtpCode
        else -> null
    } ?: return this
    return semantics { contentType = type }
}

@Composable
private fun SelectField(
    field: FormField,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val label = field.label.ifBlank { stringResource(R.string.screen_stonechat_login_form_field_generic) }
    Column(modifier = Modifier.fillMaxWidth().stonechatTestTag(NetworkLoginTestTags.field(field.id))) {
        Text(
            text = if (field.optional) stringResource(R.string.screen_stonechat_login_form_optional, label) else label,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
        field.description?.let {
            Text(text = it, style = ElementTheme.typography.fontBodySmRegular, color = ElementTheme.colors.textSecondary)
        }
        if (field.options.size <= MAX_RADIO_OPTIONS) {
            field.options.forEach { option ->
                RadioButtonListItem(
                    headline = option.label,
                    selected = option.value == value,
                    onSelect = { onValueChange(option.value) },
                    enabled = enabled,
                    compactLayout = true,
                )
            }
        } else {
            SelectDropdown(field, value, enabled, onValueChange)
        }
    }
}

@Composable
private fun SelectDropdown(
    field: FormField,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val chosen = field.options.firstOrNull { it.value == value }
    Box(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ElementTheme.colors.bgSubtleSecondary)
                .clickable(enabled = enabled, role = Role.Button) { expanded = true }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = chosen?.label ?: stringResource(R.string.screen_stonechat_login_form_choose),
                style = ElementTheme.typography.fontBodyLgRegular,
                color = if (chosen == null) ElementTheme.colors.textSecondary else ElementTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Icon(imageVector = CompoundIcons.ChevronDown(), contentDescription = null, tint = ElementTheme.colors.iconSecondary)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            field.options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        onValueChange(option.value)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** A picture from the bridge (a captcha). Decoded from base64 here, scaled down if large; nothing on failure. */
@Composable
private fun AttachmentPicture(attachment: FormAttachment, modifier: Modifier = Modifier) {
    val bitmap = remember(attachment) { decodePicture(attachment.base64) } ?: return
    Image(
        bitmap = bitmap,
        contentDescription = stringResource(R.string.screen_stonechat_login_form_picture_a11y),
        contentScale = ContentScale.Fit,
        // Scaled to the column (at most 320 dp wide, 200 dp tall): drawn at its pixel size, a captcha is tiny on a dense screen.
        modifier = modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio((bitmap.width.toFloat() / bitmap.height).coerceAtLeast(320f / 200f))
            .clip(RoundedCornerShape(12.dp))
            .background(ElementTheme.colors.bgSubtleSecondary),
    )
}

private fun decodePicture(base64: String): ImageBitmap? = runCatching {
    val bytes = Base64.decode(base64, Base64.DEFAULT)
    // Read the size first: a small file can describe a huge picture.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > MAX_PICTURE_SIDE || bounds.outHeight / sample > MAX_PICTURE_SIDE) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

@Composable
internal fun WhereAnswersGo(networkName: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(
            imageVector = CompoundIcons.Shield(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = if (networkName.isEmpty()) {
                stringResource(R.string.screen_stonechat_login_where_data_goes_generic)
            } else {
                stringResource(R.string.screen_stonechat_login_where_data_goes, networkName)
            },
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun FormHeading.text(): String = stringResource(
    when (this) {
        FormHeading.PHONE_NUMBER -> R.string.screen_stonechat_login_form_heading_phone
        FormHeading.CODE -> R.string.screen_stonechat_login_form_heading_code
        FormHeading.PASSWORD -> R.string.screen_stonechat_login_form_heading_password
        FormHeading.TOKEN -> R.string.screen_stonechat_login_form_heading_token
        FormHeading.EMAIL -> R.string.screen_stonechat_login_form_heading_email
        FormHeading.USERNAME -> R.string.screen_stonechat_login_form_heading_username
        FormHeading.CAPTCHA -> R.string.screen_stonechat_login_form_heading_captcha
        FormHeading.ADDRESS -> R.string.screen_stonechat_login_form_heading_address
        FormHeading.CHOICE -> R.string.screen_stonechat_login_form_heading_choice
        FormHeading.SIGN_IN -> R.string.screen_stonechat_login_form_heading_sign_in
    }
)

@Composable
private fun FieldAdvice.text(): String = stringResource(
    when (this) {
        FieldAdvice.TOO_SHORT -> R.string.screen_stonechat_login_advice_too_short
        FieldAdvice.TOO_LONG -> R.string.screen_stonechat_login_advice_too_long
        FieldAdvice.PATTERN -> R.string.screen_stonechat_login_advice_pattern
    }
)
