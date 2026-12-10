/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.test

import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.api.PushStatusRecorder
import ca.gureet.stonechat.features.push.api.PushStatusService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakePushStatusService(
    initialStatus: PushStatus = PushStatus.NotSetUp,
    initialBanner: PushBanner? = null,
) : PushStatusService {
    private val statusFlow = MutableStateFlow(initialStatus)
    override val status: StateFlow<PushStatus> = statusFlow
    override val banner = MutableStateFlow(initialBanner)
    var refreshCount = 0
        private set
    var checkAgainCount = 0
        private set

    fun emitStatus(status: PushStatus) {
        statusFlow.value = status
    }

    override fun refresh() {
        refreshCount++
    }

    override suspend fun checkAgain() {
        checkAgainCount++
    }
}

class FakePushStatusRecorder(
    private val holdForDistributorChoice: Boolean = false,
) : PushStatusRecorder {
    val results = mutableListOf<Result<Unit>>()

    override fun record(result: Result<Unit>) {
        results += result
    }

    override suspend fun holdForDistributorChoice(): Boolean = holdForDistributorChoice
}
