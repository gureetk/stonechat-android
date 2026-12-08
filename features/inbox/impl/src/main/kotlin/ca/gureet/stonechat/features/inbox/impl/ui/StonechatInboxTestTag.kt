/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * Test tags of the inbox, seen by UI Automator and Maestro as resource IDs (`id=` in the smoke test's screen dumps).
 * The avatar button keeps Element's `TestTags.homeScreenSettings` instead, so flows that open Settings still work.
 */
object StonechatInboxTestTag {
    const val LIST = "stonechat-inbox-list"
    const val ROW = "stonechat-inbox-row"
    const val NEW_CHAT = "stonechat-inbox-new-chat"

    // M7.
    const val CHIPS = "stonechat-inbox-chips"
    const val CHIP = "stonechat-inbox-chip"
    const val SHOW_ALL = "stonechat-inbox-show-all"
    const val ROW_MENU_NETWORK = "stonechat-inbox-row-menu-network"

    // M8a.
    const val BANNER = "stonechat-inbox-banner"
    const val REQUESTS_ROW = "stonechat-inbox-requests"
    const val REQUESTS_UNSEEN = "stonechat-inbox-requests-unseen"
    const val FAVOURITES = "stonechat-inbox-favourites"
    const val FAVOURITE = "stonechat-inbox-favourite"
    const val REQUESTS_LIST = "stonechat-requests-list"
    const val REQUESTS_EMPTY = "stonechat-requests-empty"
    const val EMPTY_CONNECT = "stonechat-inbox-empty-connect"
    const val EMPTY_NEW_CHAT = "stonechat-inbox-empty-new-chat"

    // M8b.
    /** The pill's search field on the inbox; tapping it opens the search. */
    const val SEARCH = "stonechat-inbox-search"
    const val SEARCH_FIELD = "stonechat-inbox-search-field"
    const val SEARCH_RESULTS = "stonechat-inbox-search-results"
    const val SEARCH_HINT = "stonechat-inbox-search-hint"
    const val SEARCH_EMPTY = "stonechat-inbox-search-empty"
    const val ROW_MENU_READ = "stonechat-inbox-row-menu-read"
    const val ROW_MENU_FAVOURITE = "stonechat-inbox-row-menu-favourite"
    const val ROW_MENU_MUTE = "stonechat-inbox-row-menu-mute"
    const val ROW_MENU_LEAVE = "stonechat-inbox-row-menu-leave"
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.stonechatInboxTestTag(tag: String): Modifier = semantics {
    testTag = tag
    testTagsAsResourceId = true
}
