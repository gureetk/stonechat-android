/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.push.api.GatewayKind
import ca.gureet.stonechat.features.push.api.PushProblem
import ca.gureet.stonechat.features.push.api.PushStatus

internal val aNtfy = DistributorApp(name = "ntfy", packageName = DistributorApp.NTFY_PACKAGE)

/** The setup screen's states. Add new ones at the end. */
class PushSetupStateProvider : PreviewParameterProvider<PushSetupState> {
    override val values: Sequence<PushSetupState>
        get() = sequenceOf(
            // 0: nothing done.
            aPushSetupState(permissionGranted = false),
            // 1: the permission given, no distributor.
            aPushSetupState(),
            // 2: ntfy installed, still registering.
            aPushSetupState(status = PushStatus.Registering, distributor = aNtfy),
            // 3: everything done, the test arrived.
            aPushSetupState(
                status = PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")),
                distributor = aNtfy,
                testResult = PushTestResult.Arrived(1_400),
            ),
            // 4: registered through the public gateway, the test failed.
            aPushSetupState(
                status = PushStatus.Active("ntfy", GatewayKind.Public("matrix.gateway.unifiedpush.org")),
                distributor = aNtfy,
                testResult = PushTestResult.NothingArrived,
            ),
            // 5: another distributor, and the own-gateway switch refused the public gateway.
            aPushSetupState(
                status = PushStatus.Problem(PushProblem.NoOwnGateway),
                distributor = DistributorApp(name = "Sunup", packageName = "org.example.sunup"),
                onlyOwnGateway = true,
            ),
            // 6: two notification apps installed, none chosen yet.
            aPushSetupState(
                distributorChoices = listOf(aNtfy, DistributorApp(name = "Sunup", packageName = "org.example.sunup")),
            ),
            // 7: registered through ntfy.sh, with the hint to move to the user's own server.
            aPushSetupState(
                status = PushStatus.Active("ntfy", GatewayKind.Own("ntfy.sh")),
                distributor = aNtfy,
            ),
        )
}

/** The Delivery card's states. Add new ones at the end. */
class PushDeliveryCardStateProvider : PreviewParameterProvider<PushSetupState> {
    override val values: Sequence<PushSetupState>
        get() = sequenceOf(
            // 0: not set up.
            aPushSetupState(),
            // 1: setting up.
            aPushSetupState(status = PushStatus.Registering, distributor = aNtfy),
            // 2: active through the user's own server, the test arrived.
            aPushSetupState(
                status = PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")),
                distributor = aNtfy,
                testResult = PushTestResult.Arrived(1_400),
                onlyOwnGateway = true,
            ),
            // 3: active through the public gateway; Android may put ntfy to sleep.
            aPushSetupState(
                status = PushStatus.Active("ntfy", GatewayKind.Public("matrix.gateway.unifiedpush.org")),
                distributor = aNtfy,
                distributorBatteryRestricted = true,
            ),
            // 4: the switch is on and the push server has no Matrix gateway.
            aPushSetupState(status = PushStatus.Problem(PushProblem.NoOwnGateway), distributor = aNtfy, onlyOwnGateway = true),
            // 5: the notification app was uninstalled.
            aPushSetupState(status = PushStatus.Problem(PushProblem.DistributorRemoved)),
            // 6: notifications are off.
            aPushSetupState(status = PushStatus.Problem(PushProblem.PermissionDenied), distributor = aNtfy, permissionGranted = false),
            // 7: active through ntfy.sh, a public ntfy server.
            aPushSetupState(status = PushStatus.Active("ntfy", GatewayKind.Own("ntfy.sh")), distributor = aNtfy),
            // 8: the switch refused the public gateway, but the earlier pusher could not be removed.
            aPushSetupState(status = PushStatus.Problem(PushProblem.EarlierPusherNotRemoved), distributor = aNtfy, onlyOwnGateway = true),
        )
}

internal fun aPushSetupState(
    status: PushStatus = PushStatus.NotSetUp,
    showPermissionStep: Boolean = true,
    permissionGranted: Boolean = true,
    distributor: DistributorApp? = null,
    distributorChoices: List<DistributorApp> = emptyList(),
    testResult: PushTestResult = PushTestResult.Idle,
    onlyOwnGateway: Boolean = false,
    distributorBatteryRestricted: Boolean = false,
) = PushSetupState(
    status = status,
    showPermissionStep = showPermissionStep,
    permissionGranted = permissionGranted,
    distributor = distributor,
    distributorChoices = distributorChoices,
    testResult = testResult,
    onlyOwnGateway = onlyOwnGateway,
    distributorBatteryRestricted = distributorBatteryRestricted,
    eventSink = {},
)
