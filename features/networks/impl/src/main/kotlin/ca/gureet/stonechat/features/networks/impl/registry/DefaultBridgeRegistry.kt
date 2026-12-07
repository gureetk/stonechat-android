/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.client.toUserIdOrNull
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val TAG = "StonechatBridges"

internal data class RegistryConfig(
    /** Bridges asked at the same time. */
    val bridgeConcurrency: Int = 4,
    /** Time a bridge gets to answer `whoami`. */
    val bridgeTimeoutMs: Long = 20_000,
    /** Invites accepted at the same time. */
    val joinBatchSize: Int = 4,
    val pauseBetweenBatchesMs: Long = 1_000,
    /** Invites accepted in one refresh. The rest wait for the next refresh. */
    val maxJoinsPerRefresh: Int = 100,
    val defaultRateLimitWaitMs: Long = 5_000,
    val maxRateLimitWaitMs: Long = 120_000,
    val maxAttemptsPerJoin: Int = 4,
    /** Changes within this time are saved once. */
    val saveDelayMs: Long = 2_000,
)

/**
 * The bridge registry. See [BridgeRegistry].
 *
 * On creation it loads the saved state and starts reading the SDK's space filters. Nothing else happens until
 * [refresh] is called: discovery, `whoami` for each bridge, then joining the bridge spaces and accepting invites
 * to the chats inside them. Invites to rooms outside the user's own bridge spaces are never accepted.
 *
 * [workContext] is added to everything the registry starts in [scope]. The session scope runs on the main thread,
 * so production passes the IO dispatcher here.
 */
internal class DefaultBridgeRegistry(
    private val directory: BridgeDirectory,
    private val gateway: BridgeRoomGateway,
    private val store: BridgeRegistryStore?,
    private val scope: CoroutineScope,
    private val config: RegistryConfig = RegistryConfig(),
    private val workContext: CoroutineContext = EmptyCoroutineContext,
) : BridgeRegistry {
    private val networksState = MutableStateFlow<List<Network>>(emptyList())
    private val hiddenState = MutableStateFlow<Set<RoomId>>(emptySet())
    private val botsState = MutableStateFlow<Set<UserId>>(emptySet())
    private val badgesState = MutableStateFlow<Map<RoomId, NetworkBadge>>(emptyMap())

    /** Every space the SDK has listed, with its rooms. Only bridge spaces are saved. */
    @Volatile
    private var spaceRooms: Map<RoomId, List<RoomId>> = emptyMap()

    /**
     * The rooms of each space as the SDK listed them in this run, without anything from the saved file. Invites are
     * accepted only from this map, so that a room that has since left a bridge space is never joined from stale data.
     * One map, so that a reader never pairs new spaces with old rooms.
     */
    @Volatile
    private var liveSpaceRooms: Map<RoomId, List<RoomId>> = emptyMap()

    private val stateMutex = Mutex()
    private val refreshLock = Any()
    private val refreshMutex = Mutex()
    private var running: Deferred<RefreshResult>? = null
    private val saveLock = Any()
    private var saveJob: Job? = null

    @Volatile
    private var lastDiscovery = DiscoveryOutcome.COULD_NOT_ASK

    override val networks: StateFlow<List<Network>> = networksState.asStateFlow()
    override val hiddenRoomIds: StateFlow<Set<RoomId>> = hiddenState.asStateFlow()
    override val botUserIds: StateFlow<Set<UserId>> = botsState.asStateFlow()
    override val roomBadges: StateFlow<Map<RoomId, NetworkBadge>> = badgesState.asStateFlow()

    private val loadJob: Job = scope.launch(workContext) {
        val saved = store?.load() ?: return@launch
        stateMutex.withLock {
            spaceRooms = saved.spaceRooms
            networksState.value = saved.networks
            hiddenState.value = saved.hiddenRoomIds
            botsState.value = saved.botUserIds
            rebuildIndex()
        }
    }

    init {
        scope.launch(workContext) {
            loadJob.join()
            try {
                gateway.spaceFilters.collect { onSpaceFilters(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Timber.tag(TAG).e("space filters failed: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun networkFor(roomId: RoomId): NetworkBadge? = badgesState.value[roomId]

    override fun roomsOf(networkId: String): List<RoomId> {
        val rooms = spaceRooms
        return networksState.value
            .filter { it.networkId == networkId }
            .flatMap { network -> network.logins.mapNotNull { it.spaceRoomId } }
            .flatMap { rooms[it].orEmpty() }
            .distinct()
    }

    override suspend fun refresh(): RefreshResult {
        val job = synchronized(refreshLock) {
            running?.takeIf { it.isActive } ?: scope.async(workContext) { safeRefresh() }.also { running = it }
        }
        return try {
            job.await()
        } catch (e: CancellationException) {
            // Cancelled by cancelRefresh() while the caller is still active: report it. Otherwise the caller was cancelled.
            if (job.isCancelled && currentCoroutineContext().isActive) {
                RefreshResult(discovery = lastDiscovery, bridgeCount = networksState.value.size, cancelled = true)
            } else {
                throw e
            }
        }
    }

    override fun cancelRefresh() {
        synchronized(refreshLock) { running?.cancel() }
    }

    private suspend fun safeRefresh(): RefreshResult = try {
        // A cancelled refresh stops being "active" before it has finished unwinding (a join already sent to the SDK
        // completes first). The next refresh waits for it here, so two never run at once.
        refreshMutex.withLock { doRefresh() }
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        // Never let a bug here take down the session's scope.
        Timber.tag(TAG).e("refresh failed: ${e.javaClass.simpleName}")
        RefreshResult(discovery = lastDiscovery, bridgeCount = networksState.value.size)
    }

    private suspend fun doRefresh(): RefreshResult {
        loadJob.join()
        val urls = when (val found = directory.discover()) {
            DiscoveryResult.CouldNotAsk -> {
                lastDiscovery = DiscoveryOutcome.COULD_NOT_ASK
                return RefreshResult(discovery = DiscoveryOutcome.COULD_NOT_ASK, bridgeCount = networksState.value.size)
            }
            DiscoveryResult.NonePublished -> {
                lastDiscovery = DiscoveryOutcome.NONE_PUBLISHED
                updateNetworks(emptyList())
                return RefreshResult(discovery = DiscoveryOutcome.NONE_PUBLISHED)
            }
            is DiscoveryResult.Found -> found.bridgeUrls
        }
        lastDiscovery = DiscoveryOutcome.FOUND
        val previous = networksState.value.associateBy { it.bridgeUrl }
        val semaphore = Semaphore(config.bridgeConcurrency)
        val answers = coroutineScope {
            urls.map { url ->
                async { url to semaphore.withPermit { withTimeoutOrNull(config.bridgeTimeoutMs) { directory.whoami(url) } } }
            }.awaitAll()
        }
        val networks = answers.map { (url, result) ->
            when (result) {
                is BridgeResult.Success -> result.value.toNetwork(url)
                is BridgeResult.Failure -> (previous[url] ?: placeholderNetwork(url)).copy(reachability = result.error.toReachability())
                null -> (previous[url] ?: placeholderNetwork(url)).copy(reachability = BridgeReachability.UNREACHABLE)
            }
        }
        updateNetworks(networks)
        val reachable = networks.filter { it.reachability == BridgeReachability.REACHABLE }
        val membership = syncMemberships(reachable)
        return RefreshResult(
            discovery = DiscoveryOutcome.FOUND,
            bridgeCount = networks.size,
            reachableBridgeCount = reachable.size,
            spacesJoined = membership.spacesJoined,
            spacesPending = membership.spacesPending,
            invitesAccepted = membership.invitesAccepted,
            invitesRemaining = membership.invitesRemaining,
            joinedRoomsUnavailable = membership.joinedRoomsUnavailable,
            spacesWaitingForRooms = membership.spacesWaitingForRooms,
            // The bridge makes a login's space once the login has connected.
            loginsWithoutSpace = reachable.sumOf { network -> network.logins.count { it.spaceRoomId == null } },
        )
    }

    private data class MembershipCounts(
        val spacesJoined: Int = 0,
        val spacesPending: Int = 0,
        val invitesAccepted: Int = 0,
        val invitesRemaining: Int = 0,
        val joinedRoomsUnavailable: Boolean = false,
        val spacesWaitingForRooms: Int = 0,
    )

    /**
     * Joins each bridge space the user is invited to, then accepts invites to the rooms under the bridge spaces
     * the user has joined. A space the user left or was banned from is left alone. Nothing outside the bridge
     * spaces is touched, and a chat invite is accepted only when that network's bridge bot sent it: the SDK's
     * space graph also follows `m.space.parent` claims from other spaces, which anyone can make.
     */
    private suspend fun syncMemberships(networks: List<Network>): MembershipCounts {
        val spaces = networks.flatMap { network -> network.logins.mapNotNull { it.spaceRoomId } }.distinct()
        if (spaces.isEmpty()) return MembershipCounts()
        var spacesJoined = 0
        var spacesPending = 0
        val joinedSpaces = mutableListOf<RoomId>()
        for (space in spaces) {
            when (gateway.membership(space)) {
                RoomMembership.JOINED -> joinedSpaces += space
                RoomMembership.INVITED -> if (joinWithRetry(space)) spacesJoined++ else spacesPending++
                // Sync has not delivered the invite yet. Try again on the next refresh.
                null -> spacesPending++
                // The user left or was refused on purpose.
                RoomMembership.LEFT, RoomMembership.BANNED, RoomMembership.KNOCKED -> Unit
            }
        }
        if (joinedSpaces.isEmpty()) return MembershipCounts(spacesJoined, spacesPending)
        val joinedRooms = gateway.joinedRoomIds()
            ?: return MembershipCounts(spacesJoined, spacesPending, joinedRoomsUnavailable = true)
        val live = liveSpaceRooms
        // A joined space the SDK has not listed yet in this run (just after a cold start): its invites wait.
        val spacesWaitingForRooms = joinedSpaces.count { it !in live }
        // Each candidate room with the bots of the networks whose space lists it.
        val botsOfSpace = networks.flatMap { network -> network.logins.mapNotNull { it.spaceRoomId }.map { it to network.botUserId } }
            .groupBy({ it.first }, { it.second })
        val candidates = LinkedHashMap<RoomId, MutableSet<UserId>>()
        for (space in joinedSpaces) {
            val bots = botsOfSpace[space].orEmpty().filterNotNull()
            for (room in live[space].orEmpty()) {
                if (room !in joinedRooms && room !in spaces) candidates.getOrPut(room) { mutableSetOf() } += bots
            }
        }
        val invitedRooms = candidates.keys.filter { gateway.membership(it) == RoomMembership.INVITED }
        val invited = invitedRooms.filter { room -> gateway.inviter(room)?.let { it in candidates.getValue(room) } == true }
        if (invited.size < invitedRooms.size) {
            Timber.tag(TAG).i("left ${invitedRooms.size - invited.size} invites in bridge spaces alone: not sent by the bridge bot")
        }
        var accepted = 0
        invited.take(config.maxJoinsPerRefresh).chunked(config.joinBatchSize).forEachIndexed { index, batch ->
            if (index > 0) delay(config.pauseBetweenBatchesMs)
            accepted += coroutineScope { batch.map { async { joinWithRetry(it) } }.awaitAll() }.count { it }
        }
        if (invited.isNotEmpty()) Timber.tag(TAG).d("accepted $accepted of ${invited.size} bridge invites")
        return MembershipCounts(
            spacesJoined = spacesJoined,
            spacesPending = spacesPending,
            invitesAccepted = accepted,
            invitesRemaining = invited.size - accepted,
            spacesWaitingForRooms = spacesWaitingForRooms,
        )
    }

    private suspend fun joinWithRetry(roomId: RoomId): Boolean {
        repeat(config.maxAttemptsPerJoin) { attempt ->
            when (val outcome = gateway.join(roomId)) {
                JoinOutcome.Joined -> return true
                JoinOutcome.Failed -> return false
                is JoinOutcome.RateLimited -> {
                    // No wait after the last attempt: the invite is left for the next refresh.
                    if (attempt == config.maxAttemptsPerJoin - 1) return false
                    delay((outcome.retryAfterMs ?: config.defaultRateLimitWaitMs).coerceIn(0, config.maxRateLimitWaitMs))
                }
            }
        }
        return false
    }

    private suspend fun onSpaceFilters(filters: List<SpaceRooms>) {
        if (filters.isEmpty()) return
        // Replace a space's rooms only when the space is in this emission. An empty or partial emission erases nothing.
        val merged = filters.groupBy { it.spaceId }.mapValues { (_, entries) -> entries.flatMap { it.descendants }.distinct() }
        stateMutex.withLock {
            spaceRooms = spaceRooms + merged
            liveSpaceRooms = liveSpaceRooms + merged
            rebuildIndex()
        }
        scheduleSave()
    }

    private suspend fun updateNetworks(networks: List<Network>) {
        stateMutex.withLock {
            networksState.value = networks
            hiddenState.value = networks.mapNotNull { it.managementRoomId }.toSet()
            botsState.value = networks.mapNotNull { it.botUserId }.toSet()
            rebuildIndex()
        }
        scheduleSave()
    }

    /** Call with [stateMutex] held. */
    private fun rebuildIndex() {
        val index = HashMap<RoomId, NetworkBadge>()
        for (network in networksState.value) {
            val badge = NetworkBadge(networkId = network.networkId, name = network.name, iconMxcUrl = network.iconMxcUrl)
            for (login in network.logins) {
                val space = login.spaceRoomId ?: continue
                spaceRooms[space]?.forEach { index[it] = badge }
            }
        }
        badgesState.value = index
    }

    private fun scheduleSave() {
        val store = store ?: return
        synchronized(saveLock) {
            saveJob?.cancel()
            saveJob = scope.launch(workContext) {
                delay(config.saveDelayMs)
                store.save { snapshot() }
            }
        }
    }

    private suspend fun snapshot(): RegistrySnapshot = stateMutex.withLock {
        val networks = networksState.value
        val bridgeSpaces = networks.flatMap { network -> network.logins.mapNotNull { it.spaceRoomId } }.toSet()
        RegistrySnapshot(
            networks = networks,
            hiddenRoomIds = hiddenState.value,
            botUserIds = botsState.value,
            spaceRooms = spaceRooms.filterKeys { it in bridgeSpaces },
        )
    }
}

private fun BridgeError.toReachability() = when (this) {
    BridgeError.Unreachable, BridgeError.TimedOut -> BridgeReachability.UNREACHABLE
    BridgeError.Unauthorised -> BridgeReachability.UNAUTHORISED
    is BridgeError.NotAllowed -> BridgeReachability.NOT_ALLOWED
    else -> BridgeReachability.ERROR
}

private fun hostOf(url: String): String = url.toHttpUrlOrNull()?.host ?: url

private fun placeholderNetwork(url: String) = Network(
    bridgeUrl = url,
    networkId = hostOf(url),
    name = hostOf(url),
    iconMxcUrl = null,
    networkUrl = null,
    botUserId = null,
    commandPrefix = null,
    managementRoomId = null,
    loginFlows = emptyList(),
    logins = emptyList(),
    reachability = BridgeReachability.UNREACHABLE,
)

internal fun Whoami.toNetwork(bridgeUrl: String): Network {
    val id = networkId ?: hostOf(bridgeUrl)
    return Network(
        bridgeUrl = bridgeUrl,
        networkId = id,
        name = networkName ?: id,
        iconMxcUrl = networkIconMxcUrl,
        networkUrl = networkUrl,
        botUserId = botUserId?.toUserIdOrNull(),
        commandPrefix = commandPrefix,
        managementRoomId = managementRoomId?.toRoomIdOrNull(),
        loginFlows = loginFlows,
        logins = logins,
        reachability = BridgeReachability.REACHABLE,
    )
}
