/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.api

/** M13b: the stored launcher icon, for the Settings row's second line ("Dark theme, coral icon"). */
interface LauncherIconSummary {
    fun isGraphite(): Boolean
}
