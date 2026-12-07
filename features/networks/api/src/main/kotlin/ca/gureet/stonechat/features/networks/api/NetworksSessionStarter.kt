/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

/**
 * Starts the networks work of a signed-in session: asks the bridges, joins the bridges' spaces and accepts the
 * bridges' chat invites, and keeps doing so as new bridged chats arrive. Also remembers the rooms the user leaves,
 * so that they are never joined again by the app.
 */
interface NetworksSessionStarter {
    /** Starts the work in the session's scope. Safe to call more than once: only the first call does anything. */
    fun start()

    /** Asks for a refresh soon, with retries, for example after a network was connected. Never throws. */
    fun requestRefresh()
}
