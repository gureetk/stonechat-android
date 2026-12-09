/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.api.LockScreenService

/** Seen by UI Automator and Maestro as a resource ID. */
const val STONECHAT_LOCK_COVER_TEST_TAG = "stonechat-lock-cover"

/**
 * M13b audit S1: drawn by `MainActivity` over all of its content (one marked edit). While the app is locked, Element's
 * unlock screen is a second activity that `MainActivity` starts once it is resumed; until it shows, and whenever a
 * notification tap or a link brings `MainActivity` forward over it, the last screen would be visible and take touches.
 * This cover hides it and takes every touch for as long as the state is [LockScreenLockState.Locked].
 */
@Composable
fun StonechatLockCover(
    lockScreenService: LockScreenService,
    modifier: Modifier = Modifier,
) {
    val lockState by lockScreenService.lockState.collectAsState()
    StonechatLockCoverBox(isLocked = lockState == LockScreenLockState.Locked, modifier = modifier)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun StonechatLockCoverBox(
    isLocked: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isLocked) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
            // Nothing under the cover is read out either.
            .clearAndSetSemantics {
                testTag = STONECHAT_LOCK_COVER_TEST_TAG
                testTagsAsResourceId = true
            },
    )
}
