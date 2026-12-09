/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.actionlook

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.compound.StonechatGraphite
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.modifiers.blurCompat
import io.element.android.libraries.designsystem.modifiers.canUseBlur

/** How strongly the chat behind the action sheet is blurred when the sheet is open. */
internal val ActionBackdropBlurRadius: Dp = 8.dp

/**
 * Opacity of the graphite tint over the chat. With the blur the chat is already softened, so the tint is lighter;
 * without it (Android 11 and older cannot blur) the tint alone has to push the chat to the back.
 */
internal fun actionScrimAlpha(blurSupported: Boolean): Float = if (blurSupported) 0.45f else 0.72f

/** The scrim colour of the action sheet. */
@Composable
fun actionScrimColor(): Color = actionScrimColor(blurSupported = canUseBlur())

internal fun actionScrimColor(blurSupported: Boolean): Color = StonechatGraphite.canvas.copy(alpha = actionScrimAlpha(blurSupported))

/** Softens the timeline while the action sheet is showing. A no-op below Android 12; the scrim carries the effect there. */
@Composable
fun Modifier.actionBackdrop(active: Boolean): Modifier {
    val radius by animateDpAsState(targetValue = if (active) ActionBackdropBlurRadius else 0.dp, label = "actionBackdropBlur")
    return blurCompat(radius)
}

/** The line in the action sheet that names the network the message was sent on, e.g. "Sent on WhatsApp". */
@Composable
fun actionSentOnLine(networkName: String): String = stringResource(R.string.screen_stonechat_action_sent_on, networkName)
