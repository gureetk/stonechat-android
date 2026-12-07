/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * A test tag that UI Automator and Maestro see as a resource ID, like Element's own `testTag(TestTag)`, whose
 * [io.element.android.libraries.testtags.TestTag] cannot be made outside Element's module. Used by the smoke flows.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.stonechatTestTag(tag: String): Modifier = semantics {
    testTag = tag
    testTagsAsResourceId = true
}
