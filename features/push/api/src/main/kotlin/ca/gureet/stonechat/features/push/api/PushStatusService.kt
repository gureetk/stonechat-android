/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** M14: the source of [PushStatus] for one session. */
interface PushStatusService {
    val status: StateFlow<PushStatus>

    /** The inbox banner: [PushBanner] or null. It also follows the "Not now" choice of the setup screen. */
    val banner: Flow<PushBanner?>

    /** Reads the inputs again (installed distributors, permission, stored gateway) without registering. */
    fun refresh()

    /** Runs Element's `ensurePusherIsRegistered` again and records its result. */
    suspend fun checkAgain()
}

/**
 * M14: the one-method sink Element's `LoggedInPresenter` hands the result of `ensurePusherIsRegistered` to, in place of its
 * error dialog.
 */
fun interface PushStatusRecorder {
    fun record(result: Result<Unit>)
}
