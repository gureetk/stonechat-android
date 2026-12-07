/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.compound.colors

import ca.gureet.stonechat.compound.stonechatColorsDark
import ca.gureet.stonechat.compound.stonechatColorsLight
import io.element.android.compound.tokens.generated.SemanticColors

data class SemanticColorsLightDark(
    val light: SemanticColors,
    val dark: SemanticColors,
) {
    companion object {
        // STONECHAT: the Stonechat palettes (M6) instead of Compound's.
        val default = SemanticColorsLightDark(
            light = stonechatColorsLight,
            dark = stonechatColorsDark,
        )
    }
}
