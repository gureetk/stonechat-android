/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import android.Manifest
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.impl.PushStatusSession
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.services.toolbox.api.sdk.BuildVersionSdkIntProvider
import kotlinx.coroutines.launch

/** M14: the "Set up notifications" screen and the Delivery card. */
@Inject
class PushSetupPresenter(
    private val session: PushStatusSession,
    private val pushTester: PushTester,
    private val distributorBattery: DistributorBattery,
    private val sdkIntProvider: BuildVersionSdkIntProvider,
    permissionsPresenterFactory: PermissionsPresenter.Factory,
) : Presenter<PushSetupState> {
    private val permissionsPresenter = permissionsPresenterFactory.create(Manifest.permission.POST_NOTIFICATIONS)

    @Composable
    override fun present(): PushSetupState {
        val scope = rememberCoroutineScope()
        val status by session.status.collectAsState()
        val readings by session.currentReadings().collectAsState()
        val onlyOwnGateway by remember { session.onlyOwnGateway() }.collectAsState(initial = false)
        val permissionState = permissionsPresenter.present()
        var testResult by remember { mutableStateOf<PushTestResult>(PushTestResult.Idle) }
        val showPermissionStep = remember { sdkIntProvider.isAtLeast(Build.VERSION_CODES.TIRAMISU) }

        // A permission answer changes the status too.
        LaunchedEffect(permissionState.permissionGranted) {
            session.refresh()
        }

        val distributorChoices = readings.distributorChoices
            .map { DistributorApp(name = it.name, packageName = it.value) }
            .sortedByDescending { it.isNtfy }
        val distributor = (
            readings.installedDistributors.firstOrNull { it.value == readings.storedDistributorValue }
                ?: readings.installedDistributors.firstOrNull()?.takeIf { distributorChoices.isEmpty() }
            )?.let { DistributorApp(name = it.name, packageName = it.value) }
        val batteryRestricted = remember(distributor?.packageName, status) {
            distributor != null && status is PushStatus.Active && distributorBattery.isRestricted(distributor.packageName)
        }

        fun handleEvent(event: PushSetupEvent) {
            when (event) {
                PushSetupEvent.AllowNotifications -> permissionState.eventSink(
                    if (permissionState.permissionAlreadyDenied) PermissionsEvent.OpenSystemSettingAndCloseDialog else PermissionsEvent.ForceRequestPermissions
                )
                PushSetupEvent.SendTest -> if (testResult != PushTestResult.Running) {
                    testResult = PushTestResult.Running
                    scope.launch { testResult = pushTester.run() }
                }
                PushSetupEvent.CheckAgain -> {
                    testResult = PushTestResult.Idle
                    session.launchCheckAgain()
                }
                PushSetupEvent.NotNow -> session.setNotNow()
                PushSetupEvent.Refresh -> session.refresh()
                is PushSetupEvent.ChooseDistributor -> {
                    testResult = PushTestResult.Idle
                    session.chooseDistributor(event.packageName)
                }
                is PushSetupEvent.SetOnlyOwnGateway -> {
                    testResult = PushTestResult.Idle
                    session.setOnlyOwnGateway(event.value)
                }
            }
        }

        return PushSetupState(
            status = status,
            showPermissionStep = showPermissionStep,
            permissionGranted = !showPermissionStep || permissionState.permissionGranted,
            distributor = distributor,
            distributorChoices = distributorChoices,
            testResult = testResult,
            onlyOwnGateway = onlyOwnGateway,
            distributorBatteryRestricted = batteryRestricted,
            eventSink = ::handleEvent,
        )
    }
}
