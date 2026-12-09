/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import ca.gureet.stonechat.features.appearance.api.LauncherIconSummary
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding

/** M13b: reads the stored choice (a SharedPreferences read, cached by Android after the first). */
@ContributesBinding(AppScope::class)
class DefaultLauncherIconSummary(
    private val controller: LauncherIconController,
) : LauncherIconSummary {
    override fun isGraphite(): Boolean = controller.stored() == LauncherIcon.Graphite
}
