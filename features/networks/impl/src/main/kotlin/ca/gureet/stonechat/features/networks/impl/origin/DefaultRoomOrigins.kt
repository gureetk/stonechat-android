/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.OriginSource
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import ca.gureet.stonechat.features.networks.impl.registry.BridgeRoomGateway
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val TAG = "StonechatOrigins"

internal data class OriginsConfig(
    /** Requests at the same time. */
    val concurrency: Int = 2,
    /** Pause after each request. */
    val pauseMs: Long = 300,
    /** Failed requests in a row after which no more are made until the app restarts. */
    val maxFailuresInRow: Int = 5,
    val defaultRateLimitWaitMs: Long = 5_000,
    val maxRateLimitWaitMs: Long = 60_000,
    /** Rooms kept waiting from one [RoomOrigins.resolve] call. */
    val maxQueued: Int = 200,
)

/** Everything [RoomOrigins] answers, computed at once from the four sources. */
internal data class Origins(
    val badges: Map<RoomId, NetworkBadge> = emptyMap(),
    val sources: Map<RoomId, OriginSource> = emptyMap(),
    val networks: List<NetworkBadge> = emptyList(),
    /** Rooms both the tree and the bridge info label, with different networks. The tree wins. */
    val disagreements: Int = 0,
)

/**
 * Combines the sources, strongest first (M7 brief, decision 2): the manual tag, the tree ([tree], the registry's
 * badges), the bridge info ([found]), nothing. A manual "none" removes the room. A network the registry knows keeps the
 * registry's name and icon, which came from a bridge that answered with the user's token.
 */
internal fun combineOrigins(
    tree: Map<RoomId, NetworkBadge>,
    registryNetworks: List<Network>,
    found: Map<RoomId, BridgeInfo>,
    manual: Map<RoomId, ManualEntry>,
): Origins {
    val known = LinkedHashMap<String, NetworkBadge>()
    registryNetworks.forEach { known.putIfAbsent(it.networkId, NetworkBadge(it.networkId, it.name, it.iconMxcUrl)) }
    // bridgev2 writes the bridge type (`beeper.com/dummy`, `whatsapp`) as `protocol.id`, and whoami's `network_id` can
    // differ from it (`dummy` on the rig). A protocol ID that is a registry network's bridge type means that network.
    val byBridgeType = HashMap<String, String>()
    registryNetworks.forEach { network -> network.bridgeType?.let { byBridgeType.putIfAbsent(it, network.networkId) } }
    fun networkIdOf(protocolId: String): String = if (protocolId in known) protocolId else byBridgeType[protocolId] ?: protocolId
    val fromInfo = HashMap<String, NetworkBadge>()
    found.values.forEach { info ->
        val id = networkIdOf(info.protocolId)
        fromInfo.putIfAbsent(id, NetworkBadge(id, info.protocolName ?: info.protocolId, info.protocolIconMxc))
    }
    fun badgeOf(networkId: String, fallbackName: String? = null, fallbackIcon: String? = null): NetworkBadge =
        known[networkId] ?: fromInfo[networkId] ?: NetworkBadge(networkId, fallbackName ?: networkId, fallbackIcon)

    val badges = HashMap<RoomId, NetworkBadge>()
    val sources = HashMap<RoomId, OriginSource>()
    var disagreements = 0
    for ((roomId, info) in found) {
        badges[roomId] = badgeOf(networkIdOf(info.protocolId))
        sources[roomId] = OriginSource.BRIDGE_INFO
    }
    for ((roomId, badge) in tree) {
        val previous = badges[roomId]
        if (previous != null && previous.networkId != badge.networkId) disagreements++
        badges[roomId] = badge
        sources[roomId] = OriginSource.TREE
    }
    for ((roomId, entry) in manual) {
        when (val tag = entry.tag) {
            ManualTag.None -> {
                badges.remove(roomId)
                sources.remove(roomId)
            }
            is ManualTag.Network -> {
                badges[roomId] = badgeOf(tag.networkId, entry.name, entry.iconMxcUrl)
                sources[roomId] = OriginSource.MANUAL
            }
        }
    }
    // Chips: the registry's networks with a login, in the registry's order, then any other network with a room, by name.
    val withLogin = registryNetworks.filter { it.logins.isNotEmpty() }.map { it.networkId }.distinct().mapNotNull { known[it] }
    val listed = withLogin.map { it.networkId }.toSet()
    val others = badges.values
        .filter { it.networkId !in listed }
        .distinctBy { it.networkId }
        .sortedBy { it.name.lowercase() }
    return Origins(badges = badges, sources = sources, networks = withLogin + others, disagreements = disagreements)
}

/**
 * [RoomOrigins] over the registry, the bridge info cache ([store]), the manual tags ([manual]) and the homeserver
 * ([reader]). Requests happen only through [resolve], for joined rooms that are not spaces, are not labelled yet, and
 * have a creator on the user's own server (bridged rooms are made by the bot or a ghost there; a room made only by users
 * of other servers is skipped without a request; unknown creators are asked). At most [OriginsConfig.concurrency] at a
 * time with a pause after each; after [OriginsConfig.maxFailuresInRow] failures in a row, no more for this run.
 * Logs counts and status codes only, never room IDs, names or event contents.
 */
internal class DefaultRoomOrigins(
    private val registry: BridgeRegistry,
    private val gateway: BridgeRoomGateway,
    private val reader: BridgeInfoReader,
    private val store: OriginStore,
    private val manual: ManualTagStore,
    private val ownServerName: String?,
    private val scope: CoroutineScope,
    private val workContext: CoroutineContext = EmptyCoroutineContext,
    private val config: OriginsConfig = OriginsConfig(),
    private val clock: () -> Long = System::currentTimeMillis,
) : RoomOrigins {
    private val originsState = MutableStateFlow(Origins())
    private val badgesState = MutableStateFlow<Map<RoomId, NetworkBadge>>(emptyMap())
    private val networksState = MutableStateFlow<List<NetworkBadge>>(emptyList())

    override val badges: StateFlow<Map<RoomId, NetworkBadge>> = badgesState.asStateFlow()
    override val networks: StateFlow<List<NetworkBadge>> = networksState.asStateFlow()

    private val queueLock = Any()
    private val queue = ArrayDeque<RoomId>()

    /** Rooms whose answer was too large in this run: not asked again until the app restarts. */
    private val tooLarge = HashSet<RoomId>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val workerStarted = AtomicBoolean(false)
    private val failuresInRow = AtomicInteger(0)
    private val stopped = AtomicBoolean(false)

    // Counts for the log and the rig report.
    private val requests = AtomicInteger(0)
    private val foundCount = AtomicInteger(0)
    private val noneCount = AtomicInteger(0)
    private val skippedByCreators = AtomicInteger(0)

    /** Requests made so far in this run. */
    val requestCount: Int get() = requests.get()

    /** Rooms skipped in this run because no creator is on the user's server. */
    val skippedByCreatorsCount: Int get() = skippedByCreators.get()

    init {
        scope.launch(workContext) {
            store.load()
            manual.load()
        }
        scope.launch(workContext) {
            var lastDisagreements = 0
            combine(registry.roomBadges, registry.networks, store.foundInfo, manual.tags) { tree, networks, found, tags ->
                combineOrigins(tree, networks, found, tags)
            }.collect { origins ->
                originsState.value = origins
                badgesState.value = origins.badges
                networksState.value = origins.networks
                if (origins.disagreements != lastDisagreements) {
                    lastDisagreements = origins.disagreements
                    if (origins.disagreements > 0) Timber.tag(TAG).i("${origins.disagreements} rooms where the tree and the bridge info disagree (the tree wins)")
                }
            }
        }
    }

    override fun sourceOf(roomId: RoomId): OriginSource? = originsState.value.sources[roomId]

    override fun manualTagOf(roomId: RoomId): ManualTag? = manual.tags.value[roomId]?.tag

    override fun roomsOf(networkId: String): Set<RoomId> =
        badgesState.value.filterValues { it.networkId == networkId }.keys

    override fun resolve(roomIds: Collection<RoomId>) {
        if (stopped.get()) return
        val origins = originsState.value
        val wanted = roomIds.asSequence()
            .distinct()
            .filter { !isLabelledElsewhere(it, origins) }
            .take(config.maxQueued)
            .toList()
        if (wanted.isEmpty()) return
        synchronized(queueLock) {
            queue.clear()
            queue.addAll(wanted)
        }
        startWorker()
        wake.trySend(Unit)
    }

    override suspend fun setManual(roomId: RoomId, tag: ManualTag) {
        val entry = when (tag) {
            ManualTag.None -> ManualEntry(tag)
            is ManualTag.Network -> {
                val badge = networksState.value.firstOrNull { it.networkId == tag.networkId }
                ManualEntry(tag, badge?.name, badge?.iconMxcUrl)
            }
        }
        manual.set(roomId, entry)
    }

    override suspend fun detectAgain(roomId: RoomId) {
        manual.remove(roomId)
        store.forget(roomId)
        synchronized(queueLock) {
            tooLarge.remove(roomId)
            queue.remove(roomId)
            queue.addFirst(roomId)
        }
        startWorker()
        wake.trySend(Unit)
    }

    private fun startWorker() {
        if (!workerStarted.compareAndSet(false, true)) return
        scope.launch(workContext) {
            val permits = Semaphore(config.concurrency)
            while (true) {
                val next = synchronized(queueLock) { queue.removeFirstOrNull() }
                if (next == null) {
                    logCounts()
                    wake.receive()
                    continue
                }
                if (stopped.get()) {
                    synchronized(queueLock) { queue.clear() }
                    continue
                }
                permits.acquire()
                launch {
                    try {
                        checkRoom(next)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                        Timber.tag(TAG).e("bridge info check failed: ${e.javaClass.simpleName}")
                    } finally {
                        delay(config.pauseMs)
                        permits.release()
                    }
                }
            }
        }
    }

    /**
     * True when the room needs no bridge info: the user tagged it, or the tree labels it. A room labelled by an earlier
     * bridge info answer is not skipped here: [checkRoom] asks again once that answer has expired.
     */
    private fun isLabelledElsewhere(roomId: RoomId, origins: Origins): Boolean =
        roomId in manual.tags.value || origins.sources[roomId] == OriginSource.TREE || origins.sources[roomId] == OriginSource.MANUAL

    /** Asks about one room, unless a cheaper answer exists. */
    private suspend fun checkRoom(roomId: RoomId) {
        if (stopped.get()) return
        if (isLabelledElsewhere(roomId, originsState.value)) return
        if (synchronized(queueLock) { roomId in tooLarge }) return
        val now = clock()
        if (store.isFresh(roomId, now)) return
        if (gateway.membership(roomId) != RoomMembership.JOINED) return
        if (gateway.isSpace(roomId) != false) return
        val creators = gateway.creators(roomId)
        if (creators != null && ownServerName != null && creators.none { it.domainName == ownServerName }) {
            skippedByCreators.incrementAndGet()
            return
        }
        requests.incrementAndGet()
        when (val answer = reader.bridgeInfoEvents(roomId)) {
            is StateAnswer.Events -> {
                failuresInRow.set(0)
                val parsed = answer.events.mapNotNull(::parseBridgeInfoEvent)
                val choice = chooseBridgeInfo(parsed, ownServerName, registry.botUserIds.value)
                if (choice.untrusted > 0) Timber.tag(TAG).i("${choice.untrusted} bridge info events failed the trust rule")
                if (choice.severalTrusted) Timber.tag(TAG).i("a room has bridge info from several bridges")
                val ttl = if (choice.info != null) FOUND_TTL else NONE_TTL
                if (choice.info != null) foundCount.incrementAndGet() else noneCount.incrementAndGet()
                store.put(roomId, OriginCheck(choice.info, now, now + ttl.inWholeMilliseconds))
            }
            StateAnswer.NotReadable -> {
                failuresInRow.set(0)
                noneCount.incrementAndGet()
                store.put(roomId, OriginCheck(null, now, now + NOT_READABLE_TTL.inWholeMilliseconds))
            }
            is StateAnswer.RateLimited -> {
                // Wait as asked, then go on with this room first. The wait holds this request's slot.
                delay((answer.retryAfterMs ?: config.defaultRateLimitWaitMs).coerceIn(0, config.maxRateLimitWaitMs))
                synchronized(queueLock) { if (roomId !in queue) queue.addFirst(roomId) }
                wake.trySend(Unit)
            }
            StateAnswer.TooLarge -> {
                synchronized(queueLock) { tooLarge += roomId }
            }
            is StateAnswer.Failed -> {
                Timber.tag(TAG).w("bridge info request failed: ${answer.status?.let { "HTTP $it" } ?: "no answer"}")
                if (failuresInRow.incrementAndGet() >= config.maxFailuresInRow) stop()
            }
            StateAnswer.NotSent -> stop()
        }
    }

    private fun stop() {
        if (stopped.compareAndSet(false, true)) {
            Timber.tag(TAG).w("bridge info requests stopped for this run")
        }
    }

    private var lastLoggedCounts = 0 to 0

    private fun logCounts() {
        val made = requests.get()
        val counts = made to skippedByCreators.get()
        if (counts == lastLoggedCounts) return
        lastLoggedCounts = counts
        Timber.tag(TAG).d("bridge info: $made requests, ${foundCount.get()} found, ${noneCount.get()} none, ${skippedByCreators.get()} skipped by creators")
    }
}
