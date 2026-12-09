/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.annotations.ApplicationContext

/** M13a: what the Appearance screen needs: the stored icon, and choosing one (stored first, then applied). */
interface LauncherIconController {
    fun stored(): LauncherIcon

    /** Stores [icon] and switches the launcher aliases. Returns false if the switch failed; the next start tries again. */
    fun choose(icon: LauncherIcon): Boolean
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultLauncherIconController(
    @ApplicationContext context: Context,
) : LauncherIconController {
    private val store = LauncherIconStore(context)
    private val switcher = LauncherIconSwitcher(AndroidLauncherComponents(context))

    override fun stored(): LauncherIcon = store.get()

    override fun choose(icon: LauncherIcon): Boolean {
        // Stored first: if the app is closed while the aliases change, the next start finishes the switch.
        store.set(icon)
        return switcher.apply(icon).isSuccess
    }
}
