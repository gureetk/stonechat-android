/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.messages.actionlook

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ActionLookTest {
    @Test
    fun `the tint alone is stronger than the tint over a blur`() {
        assertThat(actionScrimAlpha(blurSupported = false)).isGreaterThan(actionScrimAlpha(blurSupported = true))
    }

    @Test
    fun `the tint is never invisible and never opaque`() {
        listOf(true, false).forEach { blur ->
            assertThat(actionScrimAlpha(blur)).isGreaterThan(0.3f)
            assertThat(actionScrimAlpha(blur)).isLessThan(1f)
        }
    }

    @Test
    fun `the scrim colour carries the alpha`() {
        assertThat(actionScrimColor(blurSupported = true).alpha).isWithin(0.01f).of(actionScrimAlpha(true))
        assertThat(actionScrimColor(blurSupported = false).alpha).isWithin(0.01f).of(actionScrimAlpha(false))
    }
}
