/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.start

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val TAG = "StonechatBridges"

internal data class StartupConfig(
    /** Pauses before each retry while a refresh says another one may help. The list's length caps the retries. */
    val retryDelaysMs: List<Long> = listOf(2_000, 4_000, 8_000, 15_000, 30_000, 60_000),
    /** New bridge chats are looked at once the room index has been quiet for this long. */
    val newChatsDebounceMs: Long = 3_000,
)

/**
 * What [ca.gureet.stonechat.features.networks.api.NetworksSessionStarter] does, without DI so it can be tested.
 *
 * - Records every room the user leaves or declines in this app ([leftRoomEvents]) in [leftRooms], first, so that the
 *   registry never joins it again.
 * - Refreshes the registry at once, then again with growing pauses while the result says it may help.
 * - When the registry's room index changes (a bridge made a new chat and invited the user), runs a membership-only
 *   pass, with the same retries.
 * - [requestRefresh] runs a full refresh with retries.
 *
 * Nothing here throws: a failing registry call is logged and the loop carries on.
 */
@OptIn(FlowPreview::class)
internal class NetworksStartup(
    private val registry: BridgeRegistry,
    private val leftRooms: LeftRoomMemory,
    private val leftRoomEvents: Flow<RoomId>,
    private val scope: CoroutineScope,
    private val workContext: CoroutineContext = EmptyCoroutineContext,
    private val config: StartupConfig = StartupConfig(),
) {
    private val started = AtomicBoolean(false)
    private val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch(workContext) {
            leftRoomEvents.collect { roomId ->
                try {
                    leftRooms.rememberLeft(listOf(roomId))
                } catch (e: CancellationException) {
                    throw e
                } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                    Timber.tag(TAG).e("could not remember a left room: ${e.javaClass.simpleName}")
                }
            }
        }
        scope.launch(workContext) {
            // Subscribed before the first refresh, so a request made while it runs is not lost. A request cancels the
            // retries in progress and starts again.
            refreshRequests
                .onSubscription { emit(Unit) }
                .collectLatest { refreshWithRetries(full = true) }
        }
        scope.launch(workContext) {
            registry.roomBadges
                .map { it.keys }
                .distinctUntilChanged()
                .drop(1)
                .debounce(config.newChatsDebounceMs)
                .collectLatest { refreshWithRetries(full = false) }
        }
    }

    fun requestRefresh() {
        if (!started.get()) {
            start()
        } else {
            refreshRequests.tryEmit(Unit)
        }
    }

    // Loops may overlap (a request while new chats arrive). The registry runs one call at a time, and a membership pass
    // with nothing to do is cheap, so that is harmless.
    private suspend fun refreshWithRetries(full: Boolean) {
        var result = callRegistry(full) ?: return
        for (pause in config.retryDelaysMs) {
            if (!result.needsAnotherRefresh || result.cancelled) return
            delay(pause)
            // A login without a space needs `whoami` again; everything else only needs the membership pass.
            result = callRegistry(full = result.loginsWithoutSpace > 0) ?: return
        }
        if (result.needsAnotherRefresh) Timber.tag(TAG).i("bridge work left for later: ${result.summary()}")
    }

    private suspend fun callRegistry(full: Boolean): RefreshResult? = try {
        (if (full) registry.refresh() else registry.refreshMemberships()).also {
            Timber.tag(TAG).d("${if (full) "refresh" else "membership pass"}: ${it.summary()}")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        Timber.tag(TAG).e("refresh failed: ${e.javaClass.simpleName}")
        null
    }
}

/** Counts only: no names, IDs or URLs. */
private fun RefreshResult.summary() = "discovery=$discovery bridges=$reachableBridgeCount/$bridgeCount spacesJoined=$spacesJoined " +
    "spacesPending=$spacesPending accepted=$invitesAccepted remaining=$invitesRemaining loginsWithoutSpace=$loginsWithoutSpace " +
    "chatsWaitingForInvite=$chatsWaitingForInvite"
