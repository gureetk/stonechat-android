/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.test

import ca.gureet.stonechat.features.appearance.api.LauncherIconSummary

class FakeLauncherIconSummary(var graphite: Boolean = false) : LauncherIconSummary {
    override fun isGraphite(): Boolean = graphite
}
