/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import android.os.Parcelable
import ca.gureet.stonechat.features.inbox.impl.requests.RequestsNode
import ca.gureet.stonechat.features.push.api.PushEntryPoint
import ca.gureet.stonechat.features.networks.api.FirstRunPrompt
import ca.gureet.stonechat.features.networks.api.NetworksEntryPoint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.lifecycleScope
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.node.node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.activeElement
import com.bumble.appyx.navmodel.backstack.operation.pop
import com.bumble.appyx.navmodel.backstack.operation.push
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.home.api.HomeEntryPoint
import io.element.android.features.leaveroom.api.LeaveRoomRenderer
import io.element.android.features.rolesandpermissions.api.ChangeRoomMemberRolesEntryPoint
import io.element.android.features.rolesandpermissions.api.ChangeRoomMemberRolesListType
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.appyx.launchMolecule
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.utils.DelayedVisibility
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds

/**
 * Stonechat's inbox, in place of Element's `HomeFlowNode`. It forwards to the same [HomeEntryPoint.Callback].
 * Opening a room follows `HomeFlowNode`: a progress dialog after 400 ms while the room loads, one open at a time,
 * and on failure the room is opened by its ID without the loaded room.
 */
@ContributesNode(SessionScope::class)
@AssistedInject
class InboxFlowNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val matrixClient: MatrixClient,
    private val presenter: InboxPresenter,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    // M8b: the sheet's Leave item uses Element's leave dialogs, and its "choose new owners" step, as HomeFlowNode does.
    private val leaveRoomRenderer: LeaveRoomRenderer,
    private val changeRoomMemberRolesEntryPoint: ChangeRoomMemberRolesEntryPoint,
    // M9: "Choose your networks", opened once on first run and from the empty inbox's button.
    private val networksEntryPoint: NetworksEntryPoint,
    private val firstRunPrompt: FirstRunPrompt,
    // M14: "Set up notifications", opened from the push banner.
    private val pushEntryPoint: PushEntryPoint,
) : BaseFlowNode<InboxFlowNode.NavTarget>(
    backstack = BackStack(
        initialElement = NavTarget.Root,
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    private val callback: HomeEntryPoint.Callback = callback()
    private val stateFlow = launchMolecule { presenter.present() }

    // M8b, after HomeFlowNode.onBuilt: once the user has picked new owners for a room they own, leave it without asking again.
    override fun onBuilt() {
        super.onBuilt()
        // M9: the first time this session's inbox opens, "Choose your networks" opens over it. Marked first, so a restart
        // while the grid is open does not show it again.
        lifecycleScope.launch {
            if (firstRunPrompt.shouldShow()) {
                firstRunPrompt.markShown()
                openFirstRun()
            }
        }
        whenChildAttached {
            commonLifecycle: Lifecycle,
            changeRoomMemberRolesNode: ChangeRoomMemberRolesEntryPoint.NodeProxy,
            ->
            commonLifecycle.coroutineScope.launch {
                val isNewOwnerSelected = changeRoomMemberRolesNode.waitForCompletion()
                withContext(NonCancellable) {
                    backstack.pop()
                    if (isNewOwnerSelected) {
                        stateFlow.value.eventSink(InboxEvent.LeaveRoom(changeRoomMemberRolesNode.roomId, needsConfirmation = false))
                    }
                }
            }
        }
    }

    sealed interface NavTarget : Parcelable {
        @Parcelize
        data object Root : NavTarget

        /** M8a: the invites. */
        @Parcelize
        data object Requests : NavTarget

        /** M9: "Choose your networks". */
        @Parcelize
        data object FirstRun : NavTarget

        /** M14: "Set up notifications". */
        @Parcelize
        data object PushSetup : NavTarget

        /** M8b: Element's "choose new owners" step, before leaving a room the user is the last owner of. */
        @Parcelize
        data class SelectNewOwnersWhenLeavingRoom(val roomId: RoomId) : NavTarget
    }

    /** A quick second tap must not stack a second grid. */
    private fun openFirstRun() {
        if (backstack.elements.value.activeElement != NavTarget.FirstRun) {
            backstack.push(NavTarget.FirstRun)
        }
    }

    private fun rootNode(buildContext: BuildContext): Node {
        return node(buildContext) { modifier ->
            val state by stateFlow.collectAsState()
            val loadingJoinedRoomJob = remember { mutableStateOf<AsyncData<Job>>(AsyncData.Uninitialized) }
            if (loadingJoinedRoomJob.value.isLoading()) {
                DelayedVisibility(duration = 400.milliseconds) {
                    ProgressDialog(
                        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
                        onDismissRequest = {
                            loadingJoinedRoomJob.value.dataOrNull()?.cancel()
                            loadingJoinedRoomJob.value = AsyncData.Uninitialized
                        }
                    )
                }
            }

            fun navigateToRoom(roomId: RoomId) {
                if (!loadingJoinedRoomJob.value.isUninitialized()) {
                    Timber.w("Already loading a room, ignoring navigateToRoom for $roomId")
                    return
                }
                val job = sessionCoroutineScope.launch {
                    runCatchingExceptions {
                        matrixClient.getJoinedRoom(roomId)
                    }.fold(
                        onSuccess = { joinedRoom ->
                            if (isActive) {
                                callback.navigateToRoom(roomId = roomId, eventId = null, joinedRoom = joinedRoom)
                                loadingJoinedRoomJob.value = AsyncData.Success(coroutineContext.job)
                                // Wait a little before allowing another room to open.
                                delay(200.milliseconds)
                                loadingJoinedRoomJob.value = AsyncData.Uninitialized
                            }
                        },
                        onFailure = {
                            // Unless the user cancelled, open the room by its ID.
                            if (it !is CancellationException) {
                                callback.navigateToRoom(roomId = roomId, eventId = null, joinedRoom = null)
                            }
                            loadingJoinedRoomJob.value = AsyncData.Failure(error = it, prevData = coroutineContext.job)
                            delay(200.milliseconds)
                            loadingJoinedRoomJob.value = AsyncData.Uninitialized
                        }
                    )
                }
                loadingJoinedRoomJob.value = AsyncData.Loading(job)
            }

            InboxView(
                state = state,
                onRoomClick = ::navigateToRoom,
                onSettingsClick = callback::navigateToSettings,
                onNewChatClick = callback::navigateToCreateRoom,
                onConnectNetworkClick = { openFirstRun() },
                onRequestsClick = {
                    // A quick second tap must not stack a second Requests screen.
                    if (backstack.elements.value.activeElement != NavTarget.Requests) {
                        backstack.push(NavTarget.Requests)
                    }
                },
                onSetUpRecoveryClick = callback::navigateToSetUpRecovery,
                onConfirmRecoveryKeyClick = callback::navigateToEnterRecoveryKey,
                onSetUpPushClick = {
                    if (backstack.elements.value.activeElement != NavTarget.PushSetup) {
                        backstack.push(NavTarget.PushSetup)
                    }
                },
                modifier = modifier,
                leaveRoomView = {
                    leaveRoomRenderer.Render(
                        state = state.leaveRoomState,
                        onSelectNewOwners = { roomId -> backstack.push(NavTarget.SelectNewOwnersWhenLeavingRoom(roomId)) },
                        modifier = Modifier,
                    )
                },
            )
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        BackstackView()
    }

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node {
        return when (navTarget) {
            NavTarget.Root -> rootNode(buildContext)
            NavTarget.Requests -> {
                val requestsCallback = object : RequestsNode.Callback {
                    // The room was just joined: open it by its ID, as Element's home does after an accept.
                    override fun openRoom(roomId: RoomId) {
                        callback.navigateToRoom(roomId = roomId, eventId = null, joinedRoom = null)
                    }
                }
                createNode<RequestsNode>(buildContext, plugins = listOf(requestsCallback))
            }
            NavTarget.FirstRun -> {
                val firstRunCallback = object : NetworksEntryPoint.FirstRunCallback {
                    override fun onDone() {
                        if (backstack.elements.value.activeElement == NavTarget.FirstRun) backstack.pop()
                    }
                }
                networksEntryPoint.createFirstRunNode(this, buildContext, firstRunCallback)
            }
            NavTarget.PushSetup -> pushEntryPoint.createSetupNode(this, buildContext)
            // As HomeFlowNode: the room is joined (the user owns it), so loading it here does not wait on the network.
            is NavTarget.SelectNewOwnersWhenLeavingRoom -> {
                val room = runBlocking { matrixClient.getJoinedRoom(navTarget.roomId) } ?: error("Room ${navTarget.roomId} not found")
                changeRoomMemberRolesEntryPoint.createNode(
                    parentNode = this,
                    buildContext = buildContext,
                    room = room,
                    listType = ChangeRoomMemberRolesListType.SelectNewOwnersWhenLeaving,
                )
            }
        }
    }
}
