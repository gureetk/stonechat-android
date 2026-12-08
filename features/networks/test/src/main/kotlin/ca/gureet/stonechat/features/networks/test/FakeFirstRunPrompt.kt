/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.test

import ca.gureet.stonechat.features.networks.api.FirstRunPrompt

class FakeFirstRunPrompt(private var shown: Boolean = false) : FirstRunPrompt {
    var markShownCount = 0
        private set

    override suspend fun shouldShow() = !shown

    override suspend fun markShown() {
        shown = true
        markShownCount++
    }
}
