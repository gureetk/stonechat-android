/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import android.Manifest
import android.os.Build
import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.api.PushStatusRecorder
import ca.gureet.stonechat.features.push.api.PushStatusService
import ca.gureet.stonechat.pushproviders.unifiedpush.EarlierPusherNotRemovedException
import ca.gureet.stonechat.pushproviders.unifiedpush.NoOwnGatewayException
import ca.gureet.stonechat.pushproviders.unifiedpush.OwnGatewayUnreachableException
import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatEndpointHost
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.exception.isNetworkError
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.permissions.api.PermissionStateProvider
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.pushproviders.api.PushProvider
import io.element.android.libraries.pushproviders.api.RegistrationFailure
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.services.appnavstate.api.AppForegroundStateService
import io.element.android.services.toolbox.api.sdk.BuildVersionSdkIntProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * M14: the push status of one session. It gathers the inputs of [PushStatusCalculator] and runs it again when one changes:
 * the verification state, the app coming to the foreground, a registration result, "Never use the public gateway", or a
 * [refresh] (the screens call it when they resume, which covers the permission).
 *
 * Coming to the foreground after a registration that found no distributor, with one installed now, registers again by
 * itself: a user who installs ntfy and comes back should not have to find "Check again".
 */
@SingleIn(SessionScope::class)
@Inject
class PushStatusSession(
    private val matrixClient: MatrixClient,
    private val pushService: PushService,
    private val permissionStateProvider: PermissionStateProvider,
    private val sdkIntProvider: BuildVersionSdkIntProvider,
    private val appForegroundStateService: AppForegroundStateService,
    private val pushSetupStore: PushSetupStore,
    private val defaultPushGatewayHttpUrlProvider: DefaultPushGatewayHttpUrlProvider,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : PushStatusService, PushStatusRecorder {
    private val sessionId = matrixClient.sessionId
    private val readings = MutableStateFlow(PushReadings.Empty)
    private val lastFailure = MutableStateFlow<RegistrationFailureKind?>(null)
    private val registering = MutableStateFlow(false)

    // Until LoggedInPresenter's first registration of this run has answered, the status says "Setting up…", so the inbox
    // does not flash "not set up" while ntfy is still answering.
    private val firstResultSeen = MutableStateFlow(false)
    private val registrationMutex = Mutex()
    private val statusFlow = MutableStateFlow<PushStatus>(PushStatus.Registering)

    private val verified: Flow<Boolean?> = matrixClient.sessionVerificationService.sessionVerifiedStatus.map { it.toVerified() }

    override val status: StateFlow<PushStatus> = statusFlow

    override val banner: Flow<PushBanner?> = combine(statusFlow, verified, pushSetupStore.notNow(sessionId)) { status, verified, notNow ->
        PushStatusCalculator.banner(status, verified, notNow)
    }.distinctUntilChanged()

    init {
        combine(
            verified,
            combine(registering, firstResultSeen) { registering, seen -> registering || !seen },
            readings,
            lastFailure,
            pushSetupStore.onlyOwnGateway(sessionId),
        ) { verified, registering, readings, lastFailure, onlyOwnGateway ->
            PushStatusCalculator.calculate(
                PushStatusInputs(
                    verified = verified,
                    registering = registering,
                    readings = readings,
                    lastRegistrationFailure = lastFailure,
                    onlyOwnGateway = onlyOwnGateway,
                )
            )
        }
            .onEach { statusFlow.value = it }
            .launchIn(sessionCoroutineScope)
        // Each time the app comes to the foreground (the first value included): read again, and register again if the last
        // attempt found no distributor (or several) and there is one now.
        appForegroundStateService.isInForeground
            .filter { it }
            .onEach {
                val newReadings = read()
                val waitingForADistributor = lastFailure.value == RegistrationFailureKind.NoDistributors ||
                    lastFailure.value == RegistrationFailureKind.DistributorChoiceNeeded
                if (waitingForADistributor &&
                    newReadings.installedDistributors.isNotEmpty() &&
                    newReadings.distributorChoices.isEmpty() &&
                    matrixClient.sessionVerificationService.sessionVerifiedStatus.value == SessionVerifiedStatus.Verified
                ) {
                    checkAgain()
                }
            }
            .launchIn(sessionCoroutineScope)
        // The verification state changes what the status says at once; read again too, as Element registers on Verified.
        matrixClient.sessionVerificationService.sessionVerifiedStatus
            .drop(1)
            .onEach { read() }
            .launchIn(sessionCoroutineScope)
    }

    override fun refresh() {
        sessionCoroutineScope.launch { read() }
    }

    override suspend fun checkAgain() {
        registrationMutex.withLock {
            if (holdForDistributorChoice()) return
            registering.value = true
            try {
                record(pushService.ensurePusherIsRegistered(matrixClient))
            } finally {
                registering.value = false
            }
        }
    }

    override suspend fun holdForDistributorChoice(): Boolean {
        if (read().distributorChoices.isEmpty()) return false
        record(Result.failure(DistributorChoiceNeededException()))
        return true
    }

    /** Audit D2: the user chose a distributor on the setup screen. Registers with it, in the session's scope. */
    fun chooseDistributor(value: String) {
        sessionCoroutineScope.launch {
            registrationMutex.withLock {
                val provider = currentProvider() ?: return@withLock
                val distributor = provider.getDistributors().firstOrNull { it.value == value } ?: return@withLock
                registering.value = true
                try {
                    record(pushService.registerWith(matrixClient, provider, distributor))
                } finally {
                    registering.value = false
                }
            }
        }
    }

    override fun record(result: Result<Unit>) {
        val failure = result.exceptionOrNull()
        firstResultSeen.value = true
        lastFailure.value = failure?.toFailureKind()
        if (failure != null) {
            // The kind only: Element's messages can hold a URL.
            Timber.w("Push registration failed: ${lastFailure.value}")
        }
        refresh()
    }

    /**
     * "Never use the public gateway": stored, then registered again so the homeserver gets the gateway the switch allows.
     * In the session's scope, so leaving the screen does not cut it short.
     */
    fun setOnlyOwnGateway(value: Boolean) {
        sessionCoroutineScope.launch {
            pushSetupStore.setOnlyOwnGateway(sessionId, value)
            checkAgain()
        }
    }

    /** "Not now" on the setup screen. In the session's scope: the screen closes at once. */
    fun setNotNow() {
        sessionCoroutineScope.launch { pushSetupStore.setNotNow(sessionId, true) }
    }

    /** "Check again", in the session's scope. */
    fun launchCheckAgain() {
        sessionCoroutineScope.launch { checkAgain() }
    }

    fun onlyOwnGateway(): Flow<Boolean> = pushSetupStore.onlyOwnGateway(sessionId)

    /** The installed distributors and the stored one, for the setup screen. */
    fun currentReadings(): StateFlow<PushReadings> = readings

    private suspend fun currentProvider(): PushProvider? =
        pushService.getCurrentPushProvider(sessionId) ?: pushService.getAvailablePushProviders().firstOrNull()

    private suspend fun read(): PushReadings {
        val provider = currentProvider()
        val installed = provider?.getDistributors().orEmpty()
        val config = provider?.getPushConfig(sessionId)
        val defaultHost = StonechatEndpointHost.of(defaultPushGatewayHttpUrlProvider.provide())
        val permissionGranted = if (sdkIntProvider.isAtLeast(Build.VERSION_CODES.TIRAMISU)) {
            permissionStateProvider.isPermissionGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val newReadings = PushReadings(
            permissionGranted = permissionGranted,
            installedDistributors = installed,
            storedDistributorValue = provider?.getCurrentDistributorValue(sessionId),
            hasEndpoint = config != null,
            gateway = config?.url?.let { PushStatusCalculator.gatewayKind(StonechatEndpointHost.of(it), defaultHost) },
            distributorChoices = if (installed.size > 1 && provider?.getCurrentDistributor(sessionId) == null) installed else emptyList(),
        )
        readings.value = newReadings
        return newReadings
    }
}

private fun SessionVerifiedStatus.toVerified(): Boolean? = when (this) {
    SessionVerifiedStatus.Unknown -> null
    SessionVerifiedStatus.NotVerified -> false
    SessionVerifiedStatus.Verified -> true
}

/** M14: Element's failures, reduced to a kind. A network error while registering again is ignored, as Element's dialog did. */
internal fun Throwable.toFailureKind(): RegistrationFailureKind? = when (this) {
    is PusherRegistrationFailure.AccountNotVerified -> RegistrationFailureKind.NotVerified
    is PusherRegistrationFailure.NoDistributorsAvailable,
    is PusherRegistrationFailure.NoProvidersAvailable -> RegistrationFailureKind.NoDistributors
    is PusherRegistrationFailure.RegistrationFailure ->
        if (isRegisteringAgain && clientException.isNetworkError()) null else RegistrationFailureKind.HomeserverRejected
    is RegistrationFailure ->
        if (isRegisteringAgain && clientException.isNetworkError()) null else RegistrationFailureKind.HomeserverRejected
    is NoOwnGatewayException -> RegistrationFailureKind.NoOwnGateway
    is OwnGatewayUnreachableException -> RegistrationFailureKind.GatewayUnreachable
    is EarlierPusherNotRemovedException -> RegistrationFailureKind.EarlierPusherNotRemoved
    is DistributorChoiceNeededException -> RegistrationFailureKind.DistributorChoiceNeeded
    else -> RegistrationFailureKind.Unknown
}

/** Audit D2: several distributors are installed and none is chosen; nothing was registered. */
internal class DistributorChoiceNeededException : Exception("Several distributors are installed and none is chosen")

/** M14: the status service of the session. */
@ContributesBinding(SessionScope::class)
class SessionPushStatusService(
    session: PushStatusSession,
) : PushStatusService by session

/** M14: the sink `LoggedInPresenter` calls. */
@ContributesBinding(SessionScope::class)
class SessionPushStatusRecorder(
    session: PushStatusSession,
) : PushStatusRecorder by session
