/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package ca.gureet.stonechat.features.privacy.impl

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

private const val UNDER = "under-the-cover"

class StonechatLockCoverTest : RobolectricTest() {
    @Test
    fun `audit S1 - while locked the cover is drawn and the screen under it gets no touch`() = runAndroidComposeUiTest {
        var clicks = 0
        setCover(isLocked = true, onUnderClick = { clicks++ })
        onNodeWithTag(STONECHAT_LOCK_COVER_TEST_TAG).assertExists()
        onNodeWithTag(UNDER).performClick()
        assertThat(clicks).isEqualTo(0)
    }

    @Test
    fun `unlocked there is no cover and the screen takes touches`() = runAndroidComposeUiTest {
        var clicks = 0
        setCover(isLocked = false, onUnderClick = { clicks++ })
        onNodeWithTag(STONECHAT_LOCK_COVER_TEST_TAG).assertDoesNotExist()
        onNodeWithTag(UNDER).performClick()
        assertThat(clicks).isEqualTo(1)
    }
}

private fun AndroidComposeUiTest<ComponentActivity>.setCover(isLocked: Boolean, onUnderClick: () -> Unit) {
    setContent {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag(UNDER)
                    .clickable(onClick = onUnderClick)
            )
            StonechatLockCoverBox(isLocked = isLocked)
        }
    }
}
