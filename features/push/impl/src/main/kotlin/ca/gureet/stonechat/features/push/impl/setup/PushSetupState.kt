/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import ca.gureet.stonechat.features.push.api.PushStatus

/** M14: the "Set up notifications" screen and the Delivery card both draw from this. */
data class PushSetupState(
    val status: PushStatus,
    /** Android 13 and later only: below that there is no runtime permission and the row is hidden. */
    val showPermissionStep: Boolean,
    val permissionGranted: Boolean,
    /** The distributor in use, or the only installed one; null when none is installed or the user has to choose. */
    val distributor: DistributorApp?,
    /** Audit D2: several distributors are installed and none is chosen; ntfy first. Empty otherwise. */
    val distributorChoices: List<DistributorApp>,
    val testResult: PushTestResult,
    val onlyOwnGateway: Boolean,
    /** Android may put the distributor to sleep (it is not exempt from battery optimisation). Shown only when Active. */
    val distributorBatteryRestricted: Boolean,
    val eventSink: (PushSetupEvent) -> Unit,
)

/** An installed distributor: its label and its package. */
data class DistributorApp(val name: String, val packageName: String) {
    val isNtfy: Boolean get() = packageName == NTFY_PACKAGE

    companion object {
        const val NTFY_PACKAGE = "io.heckel.ntfy"
    }
}

sealed interface PushTestResult {
    data object Idle : PushTestResult
    data object Running : PushTestResult
    data class Arrived(val millis: Long) : PushTestResult
    data object NothingArrived : PushTestResult
    data object Failed : PushTestResult
}

sealed interface PushSetupEvent {
    data object AllowNotifications : PushSetupEvent
    data object SendTest : PushSetupEvent
    data object CheckAgain : PushSetupEvent
    data object NotNow : PushSetupEvent
    data object Refresh : PushSetupEvent
    data class SetOnlyOwnGateway(val value: Boolean) : PushSetupEvent
    data class ChooseDistributor(val packageName: String) : PushSetupEvent
}
