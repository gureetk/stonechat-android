/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl.icon

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A fake package manager: the manifest's defaults (Coral enabled, Graphite disabled), a log of every change, and an optional failure. */
class FakeLauncherComponents(
    private val enabled: MutableMap<LauncherIcon, Boolean> = mutableMapOf(LauncherIcon.Coral to true, LauncherIcon.Graphite to false),
    var failOn: Pair<LauncherIcon, Boolean>? = null,
) : LauncherComponents {
    val changes = mutableListOf<Pair<LauncherIcon, Boolean>>()

    override fun isEnabled(icon: LauncherIcon): Boolean = enabled[icon] == true

    override fun setEnabled(icon: LauncherIcon, enabled: Boolean) {
        if (failOn == (icon to enabled)) error("Simulated package manager failure")
        changes += icon to enabled
        this.enabled[icon] = enabled
    }
}

class LauncherIconSwitcherTest {
    @Test
    fun `the manifest default is Coral`() {
        val switcher = LauncherIconSwitcher(FakeLauncherComponents())
        assertThat(switcher.current()).isEqualTo(LauncherIcon.Coral)
        assertThat(LauncherIcon.DEFAULT).isEqualTo(LauncherIcon.Coral)
    }

    @Test
    fun `applying enables the new alias first, then disables the old one`() {
        val components = FakeLauncherComponents()
        val result = LauncherIconSwitcher(components).apply(LauncherIcon.Graphite)
        assertThat(result.isSuccess).isTrue()
        assertThat(components.changes).containsExactly(LauncherIcon.Graphite to true, LauncherIcon.Coral to false).inOrder()
        assertThat(LauncherIconSwitcher(components).current()).isEqualTo(LauncherIcon.Graphite)
    }

    @Test
    fun `applying the same icon twice changes nothing the second time`() {
        val components = FakeLauncherComponents()
        val switcher = LauncherIconSwitcher(components)
        switcher.apply(LauncherIcon.Graphite)
        components.changes.clear()
        assertThat(switcher.apply(LauncherIcon.Graphite).isSuccess).isTrue()
        assertThat(components.changes).isEmpty()
        assertThat(switcher.apply(LauncherIcon.Coral).isSuccess).isTrue()
        assertThat(components.changes).containsExactly(LauncherIcon.Coral to true, LauncherIcon.Graphite to false).inOrder()
    }

    @Test
    fun `a failure on the second step leaves the new alias enabled and is returned`() {
        val components = FakeLauncherComponents(failOn = LauncherIcon.Coral to false)
        val switcher = LauncherIconSwitcher(components)
        val result = switcher.apply(LauncherIcon.Graphite)
        assertThat(result.isFailure).isTrue()
        assertThat(components.isEnabled(LauncherIcon.Graphite)).isTrue()
        // Two icons rather than none; current() names no single one.
        assertThat(switcher.enabledIcons()).containsExactly(LauncherIcon.Coral, LauncherIcon.Graphite)
        assertThat(switcher.current()).isNull()
    }

    @Test
    fun `ensureMatches does nothing when the aliases already match the setting`() {
        val components = FakeLauncherComponents()
        assertThat(LauncherIconSwitcher(components).ensureMatches(LauncherIcon.Coral)).isFalse()
        assertThat(components.changes).isEmpty()
    }

    @Test
    fun `ensureMatches sets the aliases again when they do not match`() {
        val components = FakeLauncherComponents()
        assertThat(LauncherIconSwitcher(components).ensureMatches(LauncherIcon.Graphite)).isTrue()
        assertThat(components.changes).containsExactly(LauncherIcon.Graphite to true, LauncherIcon.Coral to false).inOrder()
    }

    @Test
    fun `ensureMatches finishes a switch that stopped half way`() {
        // Both enabled: the app closed after the first step, or the second step failed.
        val components = FakeLauncherComponents(enabled = mutableMapOf(LauncherIcon.Coral to true, LauncherIcon.Graphite to true))
        assertThat(LauncherIconSwitcher(components).ensureMatches(LauncherIcon.Graphite)).isTrue()
        assertThat(components.changes).containsExactly(LauncherIcon.Coral to false)
        assertThat(LauncherIconSwitcher(components).current()).isEqualTo(LauncherIcon.Graphite)
    }

    @Test
    fun `an unknown stored name reads as the default`() {
        assertThat(LauncherIcon.fromName(null)).isEqualTo(LauncherIcon.Coral)
        assertThat(LauncherIcon.fromName("Rainbow")).isEqualTo(LauncherIcon.Coral)
        assertThat(LauncherIcon.fromName("Graphite")).isEqualTo(LauncherIcon.Graphite)
    }

    @Test
    fun `the alias names match the manifest`() {
        assertThat(LauncherIcon.Coral.aliasClassName).isEqualTo("io.element.android.x.LauncherCoral")
        assertThat(LauncherIcon.Graphite.aliasClassName).isEqualTo("io.element.android.x.LauncherGraphite")
    }
}
