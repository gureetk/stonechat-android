/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.core

/**
 * M13b: Matrix-only entry points that Stonechat hides (brief Part 8; the inventory is in stonechat/build-log/M13-settings.md).
 * Each is read at one place in Element's code, marked `STONECHAT (M13b)`. The features stay in the code: set a value to
 * false to bring its entry point back.
 */
object StonechatHidden {
    /** "Create room" in Start chat: bridged chats are made on their own network; "Start a Matrix chat" with a user stays. */
    const val CREATE_ROOM = true

    /** "Browse public rooms" (the room directory) in Start chat. */
    const val ROOM_DIRECTORY = true

    /** Location in the composer's attachment sheet: bridges do not carry it. */
    const val LOCATION_SHARING = true

    /** Poll in the composer's attachment sheet: bridges do not carry polls. Polls others sent still show. */
    const val POLL_CREATION = true
}
