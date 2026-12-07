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
    /** Rooms never to join or accept by itself (owner decision, 2026-12-07: left chats stay left). */
    private val leftRooms: LeftRoomMemory? = null,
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

    /** Whether [running] is a full refresh (discovery and `whoami`), not only a membership pass. */
    private var runningIsFull = false

    /** Counts the calls to [refresh] and [refreshMemberships]. Guarded by [refreshLock]. */
    private var requestCount = 0L

    /**
     * [requestCount] when [running] started. A run answers the requests up to this number; a request made after it
     * started may come after a change the run did not see (a login completed, a bridge removed), so it gets a new run.
     */
    private var runningCovers = 0L

    /**
     * Bridges the user removed by hand in this run. Kept off the list, also when a refresh that was already running
     * writes its older answers, until discovery or the manual list names them again. Guarded by [refreshLock].
     */
    private var forgotten: Set<String> = emptySet()

    /** The networks that answered `whoami` in the last refresh of this run. Null before the first one. Guarded by [refreshLock]. */
    private var reachableThisRun: List<Network>? = null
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

    override suspend fun refresh(): RefreshResult = runOrJoin(full = true)

    override suspend fun refreshMemberships(): RefreshResult = runOrJoin(full = false)

    /**
     * Joins the running pass when it started after this call and does at least what was asked (a full refresh also
     * runs the membership pass). Otherwise waits for it to end, then starts one: the running pass may have read the
     * bridges or the rooms before the change that made the caller ask.
     */
    private suspend fun runOrJoin(full: Boolean): RefreshResult {
        val request = synchronized(refreshLock) { ++requestCount }
        while (true) {
            val (job, answersRequest) = synchronized(refreshLock) {
                val current = running?.takeIf { it.isActive }
                when {
                    current == null -> startLocked(full) to true
                    runningCovers >= request && (runningIsFull || !full) -> current to true
                    else -> current to false
                }
            }
            val result = await(job)
            if (answersRequest || result.cancelled) return result
        }
    }

    /** Call with [refreshLock] held. A membership pass before any full refresh in this run is a full refresh. */
    private fun startLocked(full: Boolean): Deferred<RefreshResult> {
        // Read once, here: the pass works on the bridges as they were when it started.
        val targets = reachableThisRun.takeUnless { full }
        runningIsFull = targets == null
        runningCovers = requestCount
        return scope.async(workContext) {
            safeRun { if (targets == null) doRefresh() else membershipPass(targets) }
        }.also { running = it }
    }

    /**
     * Takes a bridge off the list at once: the user removed it by hand. Without this, a refresh while the homeserver
     * cannot be asked would keep showing it. It comes back only when discovery or the manual list names it again.
     */
    suspend fun forgetBridge(bridgeUrl: String) {
        synchronized(refreshLock) {
            forgotten = forgotten + bridgeUrl
            reachableThisRun = reachableThisRun?.filter { it.bridgeUrl != bridgeUrl }
        }
        // Filters the list as it is when the lock is taken, not a copy read before: a refresh may write in between.
        updateNetworks { current -> current }
    }

    private suspend fun await(job: Deferred<RefreshResult>): RefreshResult {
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

    private suspend fun safeRun(work: suspend () -> RefreshResult): RefreshResult = try {
        // A cancelled refresh stops being "active" before it has finished unwinding (a join already sent to the SDK
        // completes first). The next refresh waits for it here, so two never run at once.
        refreshMutex.withLock { work() }
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        // Never let a bug here take down the session's scope.
        Timber.tag(TAG).e("refresh failed: ${e.javaClass.simpleName}")
        RefreshResult(discovery = lastDiscovery, bridgeCount = networksState.value.size)
    }

    private suspend fun doRefresh(): RefreshResult {
        loadJob.join()
        // When the homeserver could not be asked, only the bridges the user added by hand are asked. The others keep
        // their known data, because they are not allowed to receive the token until discovery lists them again.
        var onlyManual = false
        val urls = when (val found = directory.discover()) {
            DiscoveryResult.CouldNotAsk -> {
                lastDiscovery = DiscoveryOutcome.COULD_NOT_ASK
                val manual = directory.manualBridgeUrls()
                synchronized(refreshLock) { forgotten = forgotten - manual.toSet() }
                if (manual.isEmpty()) {
                    return RefreshResult(discovery = DiscoveryOutcome.COULD_NOT_ASK, bridgeCount = networksState.value.size)
                }
                onlyManual = true
                manual
            }
            DiscoveryResult.NonePublished -> {
                lastDiscovery = DiscoveryOutcome.NONE_PUBLISHED
                updateNetworks { emptyList() }
                synchronized(refreshLock) { reachableThisRun = emptyList() }
                return RefreshResult(discovery = DiscoveryOutcome.NONE_PUBLISHED)
            }
            is DiscoveryResult.Found -> {
                lastDiscovery = DiscoveryOutcome.FOUND
                synchronized(refreshLock) { forgotten = forgotten - found.bridgeUrls.toSet() }
                found.bridgeUrls
            }
        }
        val previous = networksState.value.associateBy { it.bridgeUrl }
        val semaphore = Semaphore(config.bridgeConcurrency)
        val answers = coroutineScope {
            urls.map { url ->
                async { url to semaphore.withPermit { withTimeoutOrNull(config.bridgeTimeoutMs) { directory.whoami(url) } } }
            }.awaitAll()
        }
        val asked = answers.map { (url, result) ->
            when (result) {
                is BridgeResult.Success -> result.value.toNetwork(url)
                is BridgeResult.Failure -> (previous[url] ?: placeholderNetwork(url)).copy(reachability = result.error.toReachability())
                null -> (previous[url] ?: placeholderNetwork(url)).copy(reachability = BridgeReachability.UNREACHABLE)
            }
        }
        // With only the manual bridges asked, the other bridges keep what is known of them.
        val shown = updateNetworks { current -> if (onlyManual) current.filter { it.bridgeUrl !in urls } + asked else asked }
        val answered = asked.filter { it.reachability == BridgeReachability.REACHABLE }
        // With only the manual bridges asked, the bridges that answered earlier in this run stay trusted. Read and
        // written in one lock with the forgotten bridges, so a bridge removed meanwhile does not come back.
        val reachable = synchronized(refreshLock) {
            val previouslyReachable = if (onlyManual) reachableThisRun.orEmpty().filter { it.bridgeUrl !in urls } else emptyList()
            (previouslyReachable + answered).filter { it.bridgeUrl !in forgotten }.also { reachableThisRun = it }
        }
        return membershipPass(reachable, bridgeCount = shown.size)
    }

    /** Joins spaces and accepts chat invites for [reachable], the networks that answered `whoami` in this run. */
    private suspend fun membershipPass(reachable: List<Network>, bridgeCount: Int = networksState.value.size): RefreshResult {
        val membership = syncMemberships(reachable)
        return RefreshResult(
            discovery = lastDiscovery,
            bridgeCount = bridgeCount,
            reachableBridgeCount = reachable.size,
            spacesJoined = membership.spacesJoined,
            spacesPending = membership.spacesPending,
            invitesAccepted = membership.invitesAccepted,
            invitesRemaining = membership.invitesRemaining,
            joinedRoomsUnavailable = membership.joinedRoomsUnavailable,
            spacesWaitingForRooms = membership.spacesWaitingForRooms,
            chatsWaitingForInvite = membership.chatsWaitingForInvite,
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
        val chatsWaitingForInvite: Int = 0,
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
        val newlyLeft = mutableListOf<RoomId>()
        // Rooms this pass joined and the SDK has seen joined. Remembered as joined like the ones found joined, so that a
        // later invite to one of them is read as "left elsewhere". A join the SDK has not shown yet waits for a refresh
        // that sees it, because the SDK may still list the room as invited for a moment.
        val seenJoined = mutableListOf<RoomId>()
        for (space in spaces) {
            if (isRememberedLeft(space)) continue
            when (gateway.membership(space)) {
                RoomMembership.JOINED -> joinedSpaces += space
                RoomMembership.INVITED -> if (wasJoined(space)) {
                    // Joined before, invited again: the user left it somewhere else.
                    newlyLeft += space
                } else {
                    when (joinWithRetry(space)) {
                        JoinResult.JOINED_SEEN -> {
                            spacesJoined++
                            seenJoined += space
                        }
                        JoinResult.JOINED -> spacesJoined++
                        JoinResult.NOT_JOINED -> spacesPending++
                        JoinResult.LEFT_MEANWHILE -> Unit
                    }
                }
                // Sync has not delivered the invite yet. Try again on the next refresh.
                null -> spacesPending++
                // The user left or was refused on purpose. Remember it, so a new invite is not accepted either.
                RoomMembership.LEFT, RoomMembership.BANNED -> newlyLeft += space
                RoomMembership.KNOCKED -> Unit
            }
        }
        leftRooms?.rememberJoined(joinedSpaces + seenJoined)
        if (joinedSpaces.isEmpty()) {
            leftRooms?.rememberLeft(newlyLeft)
            return MembershipCounts(spacesJoined, spacesPending)
        }
        val joinedRooms = gateway.joinedRoomIds()
        if (joinedRooms == null) {
            leftRooms?.rememberLeft(newlyLeft)
            return MembershipCounts(spacesJoined, spacesPending, joinedRoomsUnavailable = true)
        }
        val live = liveSpaceRooms
        // A joined space the SDK has not listed yet in this run (just after a cold start): its invites wait.
        val spacesWaitingForRooms = joinedSpaces.count { it !in live }
        // Each candidate room with the bots of the networks whose space lists it.
        val botsOfSpace = networks.flatMap { network -> network.logins.mapNotNull { it.spaceRoomId }.map { it to network.botUserId } }
            .groupBy({ it.first }, { it.second })
        val candidates = LinkedHashMap<RoomId, MutableSet<UserId>>()
        val joinedChats = mutableListOf<RoomId>()
        for (space in joinedSpaces) {
            val bots = botsOfSpace[space].orEmpty().filterNotNull()
            for (room in live[space].orEmpty()) {
                if (room in spaces) continue
                if (room in joinedRooms) joinedChats += room else candidates.getOrPut(room) { mutableSetOf() } += bots
            }
        }
        leftRooms?.rememberJoined(joinedChats)
        val invitedRooms = mutableListOf<RoomId>()
        // Rooms a bridge space lists before sync has delivered the user's invite to them: a space's `m.space.child`
        // can arrive first. They are counted, so the caller refreshes again (a bounded number of times) instead of
        // waiting for a change of the space's rooms that will not come.
        var chatsWaitingForInvite = 0
        for (room in candidates.keys) {
            if (isRememberedLeft(room)) continue
            when (gateway.membership(room)) {
                RoomMembership.INVITED -> if (wasJoined(room)) newlyLeft += room else invitedRooms += room
                RoomMembership.LEFT, RoomMembership.BANNED -> newlyLeft += room
                null -> chatsWaitingForInvite++
                RoomMembership.JOINED, RoomMembership.KNOCKED -> Unit
            }
        }
        leftRooms?.rememberLeft(newlyLeft)
        if (newlyLeft.isNotEmpty()) Timber.tag(TAG).i("${newlyLeft.size} bridge rooms the user left are not joined again")
        val inviters = invitedRooms.associateWith { gateway.inviter(it) }
        // The inviter is not known yet (sync has not delivered the invite's event): ask again later, as above.
        chatsWaitingForInvite += inviters.count { it.value == null }
        val invited = invitedRooms.filter { room -> inviters[room]?.let { it in candidates.getValue(room) } == true }
        val notFromBot = inviters.count { (room, inviter) -> inviter != null && inviter !in candidates.getValue(room) }
        if (notFromBot > 0) Timber.tag(TAG).i("left $notFromBot invites in bridge spaces alone: not sent by the bridge bot")
        var accepted = 0
        var skipped = 0
        invited.take(config.maxJoinsPerRefresh).chunked(config.joinBatchSize).forEachIndexed { index, batch ->
            if (index > 0) delay(config.pauseBetweenBatchesMs)
            // Each join checks again that the user has not declined the invite in the meantime (see joinWithRetry).
            val results = coroutineScope { batch.map { room -> async { room to joinWithRetry(room) } }.awaitAll() }
            val seenJoinedChats = mutableListOf<RoomId>()
            for ((room, result) in results) {
                when (result) {
                    JoinResult.JOINED_SEEN -> {
                        accepted++
                        seenJoinedChats += room
                    }
                    JoinResult.JOINED -> accepted++
                    JoinResult.LEFT_MEANWHILE -> skipped++
                    JoinResult.NOT_JOINED -> Unit
                }
            }
            // Remembered after each batch, so a pass stopped between batches keeps what the earlier ones joined.
            leftRooms?.rememberJoined(seenJoinedChats)
        }
        if (invited.isNotEmpty()) Timber.tag(TAG).d("accepted $accepted of ${invited.size} bridge invites")
        return MembershipCounts(
            spacesJoined = spacesJoined,
            spacesPending = spacesPending,
            invitesAccepted = accepted,
            invitesRemaining = invited.size - accepted - skipped,
            spacesWaitingForRooms = spacesWaitingForRooms,
            chatsWaitingForInvite = chatsWaitingForInvite,
        )
    }

    private suspend fun isRememberedLeft(roomId: RoomId) = leftRooms?.isLeft(roomId) == true

    private suspend fun wasJoined(roomId: RoomId) = leftRooms?.wasJoined(roomId) == true

    private enum class JoinResult {
        /** Joined, and the SDK already lists the room as joined. */
        JOINED_SEEN,

        /** Joined, but the SDK did not show it yet. */
        JOINED,
        NOT_JOINED,

        /** The user left or declined the room before this attempt. Not joined. */
        LEFT_MEANWHILE,
    }

    private suspend fun joinWithRetry(roomId: RoomId): JoinResult {
        repeat(config.maxAttemptsPerJoin) { attempt ->
            // Checked before every attempt: a rate-limit wait can last two minutes, and the user may decline meanwhile.
            if (isRememberedLeft(roomId)) return JoinResult.LEFT_MEANWHILE
            when (val outcome = gateway.join(roomId)) {
                JoinOutcome.Joined -> return JoinResult.JOINED_SEEN
                JoinOutcome.JoinedNotSeenYet -> return JoinResult.JOINED
                JoinOutcome.Failed -> return JoinResult.NOT_JOINED
                is JoinOutcome.RateLimited -> {
                    // No wait after the last attempt: the invite is left for the next refresh.
                    if (attempt == config.maxAttemptsPerJoin - 1) return JoinResult.NOT_JOINED
                    delay((outcome.retryAfterMs ?: config.defaultRateLimitWaitMs).coerceIn(0, config.maxRateLimitWaitMs))
                }
            }
        }
        return JoinResult.NOT_JOINED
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

    /**
     * Sets the list to what [update] makes of the current one, without the forgotten bridges, and returns it. Both are
     * read while [stateMutex] is held, so a [forgetBridge] and a refresh that run at the same time cannot undo each
     * other's change.
     */
    private suspend fun updateNetworks(update: (current: List<Network>) -> List<Network>): List<Network> {
        val networks = stateMutex.withLock {
            val gone = synchronized(refreshLock) { forgotten }
            val all = update(networksState.value)
            val networks = if (gone.isEmpty()) all else all.filter { it.bridgeUrl !in gone }
            networksState.value = networks
            hiddenState.value = networks.mapNotNull { it.managementRoomId }.toSet()
            botsState.value = networks.mapNotNull { it.botUserId }.toSet()
            rebuildIndex()
            networks
        }
        scheduleSave()
        return networks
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
