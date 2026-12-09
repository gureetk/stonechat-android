/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import timber.log.Timber

/** The package manager seam: whether a launcher alias is enabled, and enabling or disabling it without killing the app. */
interface LauncherComponents {
    fun isEnabled(icon: LauncherIcon): Boolean

    fun setEnabled(icon: LauncherIcon, enabled: Boolean)
}

/**
 * M13a: switches the launcher icon by enabling one launcher alias and disabling the other.
 *
 * The new alias is enabled first, then the old one disabled, so that a failure half way leaves two icons rather than none. Each step
 * is skipped when the component is already in the wanted state, so applying the same icon twice changes nothing.
 */
class LauncherIconSwitcher(private val components: LauncherComponents) {
    /** The icons whose alias is enabled now. Normally exactly one. */
    fun enabledIcons(): Set<LauncherIcon> = LauncherIcon.entries.filter { components.isEnabled(it) }.toSet()

    /** The icon the launcher shows, or null when not exactly one alias is enabled. */
    fun current(): LauncherIcon? = enabledIcons().singleOrNull()

    /** Shows [icon]: enables its alias, then disables the others. A failure is returned, not thrown. */
    fun apply(icon: LauncherIcon): Result<Unit> = runCatching {
        if (!components.isEnabled(icon)) {
            components.setEnabled(icon, true)
        }
        LauncherIcon.entries.filter { it != icon && components.isEnabled(it) }.forEach { other ->
            components.setEnabled(other, false)
        }
    }.onFailure { Timber.w(it, "Could not switch the launcher icon to $icon") }

    /** Called at every start with the stored setting: sets the aliases again if they do not match it. Returns true if anything changed. */
    fun ensureMatches(setting: LauncherIcon): Boolean {
        if (enabledIcons() == setOf(setting)) return false
        apply(setting)
        return true
    }
}

/** The real [LauncherComponents], over the app's own [PackageManager]. Both changes use DONT_KILL_APP. */
class AndroidLauncherComponents(context: Context) : LauncherComponents {
    private val packageManager = context.packageManager
    private val packageName = context.packageName

    private fun component(icon: LauncherIcon) = ComponentName(packageName, icon.aliasClassName)

    override fun isEnabled(icon: LauncherIcon): Boolean {
        return when (packageManager.getComponentEnabledSetting(component(icon))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == LauncherIcon.DEFAULT
            else -> false
        }
    }

    override fun setEnabled(icon: LauncherIcon, enabled: Boolean) {
        packageManager.setComponentEnabledSetting(
            component(icon),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
