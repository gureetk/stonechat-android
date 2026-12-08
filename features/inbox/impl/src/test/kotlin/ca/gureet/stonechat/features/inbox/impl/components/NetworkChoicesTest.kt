/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import ca.gureet.stonechat.features.inbox.impl.InboxRowMenu
import ca.gureet.stonechat.features.inbox.impl.aPreviewRowMenu
import ca.gureet.stonechat.features.networks.api.ManualTag
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NetworkChoicesTest {
    // The preview menu offers WhatsApp, Signal and Telegram: the choice is Automatic, the three, None.
    @Test
    fun `the current tag is selected`() {
        assertThat(NetworkChoices.selectedIndex(aPreviewRowMenu(manualTag = null))).isEqualTo(0)
        assertThat(NetworkChoices.selectedIndex(aPreviewRowMenu(manualTag = ManualTag.Network("signal")))).isEqualTo(2)
        assertThat(NetworkChoices.selectedIndex(aPreviewRowMenu(manualTag = ManualTag.None))).isEqualTo(4)
        // A tag for a network that is no longer offered selects Automatic.
        assertThat(NetworkChoices.selectedIndex(aPreviewRowMenu(manualTag = ManualTag.Network("gone")))).isEqualTo(0)
    }

    @Test
    fun `a choice maps to a tag`() {
        val menu = aPreviewRowMenu()
        assertThat(NetworkChoices.tagAt(menu, 0)).isNull()
        assertThat(NetworkChoices.tagAt(menu, 1)).isEqualTo(ManualTag.Network("whatsapp"))
        assertThat(NetworkChoices.tagAt(menu, 3)).isEqualTo(ManualTag.Network("telegram"))
        assertThat(NetworkChoices.tagAt(menu, 4)).isEqualTo(ManualTag.None)
    }

    private fun InboxRowMenu.networkItems() = items().filter { it == InboxRowMenuItem.Network || it == InboxRowMenuItem.DetectAgain }

    @Test
    fun `detect again shows for a badge or a tag only`() {
        assertThat(aPreviewRowMenu().networkItems()).containsExactly(InboxRowMenuItem.Network, InboxRowMenuItem.DetectAgain).inOrder()
        assertThat(aPreviewRowMenu(network = null, source = null).networkItems()).containsExactly(InboxRowMenuItem.Network)
        assertThat(aPreviewRowMenu(network = null, source = null, manualTag = ManualTag.None).networkItems())
            .containsExactly(InboxRowMenuItem.Network, InboxRowMenuItem.DetectAgain).inOrder()
    }
}
