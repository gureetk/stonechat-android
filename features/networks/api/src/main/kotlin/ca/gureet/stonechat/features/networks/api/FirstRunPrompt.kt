/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

/**
 * M9: whether "Choose your networks" should open by itself. It does so once per session, the first time the inbox
 * opens, and the answer is kept in a file in the session's files directory.
 */
interface FirstRunPrompt {
    /** True until [markShown] has been called for this session. Never throws: a file that cannot be read means "not shown". */
    suspend fun shouldShow(): Boolean

    /** Remembers that the grid was shown. Call it when opening the grid, not when the user leaves it. */
    suspend fun markShown()
}
