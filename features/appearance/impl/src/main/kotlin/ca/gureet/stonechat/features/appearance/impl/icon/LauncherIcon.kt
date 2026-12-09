/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

/**
 * M13a: the two launcher icons. Each is an `activity-alias` of MainActivity in the app manifest with its own icon; exactly one is
 * enabled. [aliasClassName] is the alias's full name: alias names are relative to the app's namespace (`io.element.android.x`),
 * which the `.debug` application ID suffix does not change.
 */
enum class LauncherIcon(val aliasClassName: String) {
    /** The default (enabled in the manifest). */
    Coral("io.element.android.x.LauncherCoral"),
    Graphite("io.element.android.x.LauncherGraphite"),
    ;

    companion object {
        val DEFAULT = Coral

        fun fromName(name: String?): LauncherIcon = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
