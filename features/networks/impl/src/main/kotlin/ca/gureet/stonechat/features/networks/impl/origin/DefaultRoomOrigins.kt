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
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val TAG = "StonechatOrigins"

/** Pauses double at most this many times (then [OriginsConfig.maxFailurePauseMs] holds anyway). */
private const val PAUSE_MAX_DOUBLINGS = 10

internal data class OriginsConfig(
    /** Requests at the same time. */
    val concurrency: Int = 2,
    /** Pause after each request. */
    val pauseMs: Long = 300,
    /** Failed requests in a row (or [maxRateLimitsInRow] 429s) after which requests pause (second M7 audit). */
    val maxFailuresInRow: Int = 5,
    /** The first pause. Each pause in a row doubles it, up to [maxFailurePauseMs]; an answer resets it. */
    val failurePauseMs: Long = 5 * 60_000L,
    val maxFailurePauseMs: Long = 60 * 60_000L,
    val defaultRateLimitWaitMs: Long = 5_000,
    /** Shortest wait after a 429, also when the server asks for none. */
    val minRateLimitWaitMs: Long = 1_000,
    val maxRateLimitWaitMs: Long = 60_000,
    /** 429 answers in a row after which requests pause, like [maxFailuresInRow] failures. */
    val maxRateLimitsInRow: Int = 10,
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
 * badges), the bridge info ([found]), nothing. A manual "none" removes the room. Bridge info labels a room only with a
 * network of [registryNetworks], and only when its bot is that network's bot ([labelOf], checked here every time, so a
 * registry that loads late still counts and a cached answer is checked again). A network's badge is the registry's
 * name and icon, which came from a bridge that answered with the user's token, never the event's.
 */
internal fun combineOrigins(
    tree: Map<RoomId, NetworkBadge>,
    registryNetworks: List<Network>,
    found: Map<RoomId, List<BridgeInfo>>,
    manual: Map<RoomId, ManualEntry>,
    ownServerName: String?,
): Origins {
    val known = LinkedHashMap<String, NetworkBadge>()
    registryNetworks.forEach { known.putIfAbsent(it.networkId, NetworkBadge(it.networkId, it.name, it.iconMxcUrl)) }
    fun badgeOf(networkId: String, fallbackName: String? = null, fallbackIcon: String? = null): NetworkBadge =
        known[networkId] ?: NetworkBadge(networkId, fallbackName ?: networkId, fallbackIcon)

    val badges = HashMap<RoomId, NetworkBadge>()
    val sources = HashMap<RoomId, OriginSource>()
    var disagreements = 0
    for ((roomId, candidates) in found) {
        val (_, network) = labelOf(candidates, ownServerName, registryNetworks) ?: continue
        badges[roomId] = badgeOf(network.networkId)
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

/** What one [DefaultRoomOrigins.checkRoom] did. */
internal enum class CheckOutcome {
    /** No request was made: the room needs none, or cannot be asked about. */
    SKIPPED,

    /** A request was made and answered for good (or failed). */
    ASKED,

    /** A request was made and answered 429: the room goes back to the front of the queue. */
    RATE_LIMITED,
}

/**
 * [RoomOrigins] over the registry, the bridge info cache ([store]), the manual tags ([manual]) and the homeserver
 * ([reader]). Requests happen only through [resolve], for joined rooms that are not spaces, are not labelled yet, and
 * have a creator on the user's own server (bridged rooms are made by the bot or a ghost there; a room made only by users
 * of other servers is skipped without a request; unknown creators are asked). The creators check only saves requests:
 * it is not part of the trust rule, and room version 12's `additional_creators` lets a room claim any creator.
 *
 * Nothing is asked before both stores have loaded. At most [OriginsConfig.concurrency] requests at a time, never two for
 * the same room, with a pause after each request (none after a room that needed no request). A 429 pauses every slot
 * until its wait is over; after [OriginsConfig.maxRateLimitsInRow] of them in a row, or [OriginsConfig.maxFailuresInRow]
 * failures in a row, no more requests for this run. Logs counts and status codes only, never room IDs, names or event
 * contents.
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

    /** Rooms being checked now. Guarded by [queueLock]. */
    private val inFlight = HashSet<RoomId>()

    /** No request is sent before this time ([clock]), after a 429. */
    private val rateLimitedUntilMs = AtomicLong(0)
    private val rateLimitsInRow = AtomicInteger(0)

    /** Rooms whose answer was too large, or whose ID cannot be asked about, in this run: not asked again until the app restarts. */
    private val tooLarge = HashSet<RoomId>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val workerStarted = AtomicBoolean(false)
    private val failuresInRow = AtomicInteger(0)

    /**
     * No request is sent before this time ([clock]) after [OriginsConfig.maxFailuresInRow] failures or
     * [OriginsConfig.maxRateLimitsInRow] 429s in a row. [detectAgain] ends it, which also wakes a slot waiting on it.
     */
    private val pausedUntilMs = MutableStateFlow(0L)
    private val pausesInRow = AtomicInteger(0)

    /** Only when the request cannot be made at all (no usable base URL or token): nothing is sent until the app restarts. */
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

    /** Both stores loaded. The worker waits for it, so a manual tag is known before its room could be asked about. */
    private val loadJob: Job = scope.launch(workContext) {
        store.load()
        manual.load()
    }

    init {
        scope.launch(workContext) {
            var lastDisagreements = 0
            combine(registry.roomBadges, registry.networks, store.foundInfo, manual.tags) { tree, networks, found, tags ->
                combineOrigins(tree, networks, found, tags, ownServerName)
            }.collect { origins ->
                originsState.value = origins
                badgesState.value = origins.badges
                networksState.value = origins.networks
                if (origins.disagreements != lastDisagreements) {
                    lastDisagreements = origins.disagreements
                    if (origins.disagreements > 0) {
                        Timber.tag(TAG).i("${origins.disagreements} rooms where the tree and the bridge info disagree (the tree wins)")
                    }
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
            // A room being asked about now is not queued again: its answer is on the way.
            queue.addAll(wanted.filter { it !in inFlight })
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
        // The user asked: a pause after failures ends now (a 429's own wait still holds).
        if (pausedUntilMs.value > clock()) {
            pausedUntilMs.value = 0L
            Timber.tag(TAG).i("bridge info pause ended by Detect again")
        }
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
            loadJob.join()
            val permits = Semaphore(config.concurrency)
            while (true) {
                val next = synchronized(queueLock) {
                    var room = queue.removeFirstOrNull()
                    while (room != null && room in inFlight) room = queue.removeFirstOrNull()
                    room?.also { inFlight += it }
                }
                if (next == null) {
                    logCounts()
                    wake.receive()
                    continue
                }
                if (stopped.get()) {
                    synchronized(queueLock) {
                        inFlight -= next
                        queue.clear()
                    }
                    continue
                }
                permits.acquire()
                launch {
                    var outcome = CheckOutcome.ASKED
                    try {
                        outcome = checkRoom(next)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                        Timber.tag(TAG).e("bridge info check failed: ${e.javaClass.simpleName}")
                    } finally {
                        synchronized(queueLock) {
                            inFlight -= next
                            if (outcome == CheckOutcome.RATE_LIMITED && next !in queue) queue.addFirst(next)
                        }
                        if (outcome == CheckOutcome.RATE_LIMITED) wake.trySend(Unit)
                        try {
                            // A room that needed no request costs no pause: scrolling past known rooms stays quick.
                            if (outcome != CheckOutcome.SKIPPED) delay(config.pauseMs)
                        } finally {
                            permits.release()
                        }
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
        // The manual tags themselves, not the combined sources, which lag behind a tag just removed (second audit, L1).
        roomId in manual.tags.value || origins.sources[roomId] == OriginSource.TREE

    /** Asks about one room, unless a cheaper answer exists. */
    private suspend fun checkRoom(roomId: RoomId): CheckOutcome {
        if (stopped.get()) return CheckOutcome.SKIPPED
        if (isLabelledElsewhere(roomId, originsState.value)) return CheckOutcome.SKIPPED
        if (synchronized(queueLock) { roomId in tooLarge }) return CheckOutcome.SKIPPED
        if (store.isFresh(roomId, clock())) return CheckOutcome.SKIPPED
        if (gateway.membership(roomId) != RoomMembership.JOINED) return CheckOutcome.SKIPPED
        if (gateway.isSpace(roomId) != false) return CheckOutcome.SKIPPED
        // Saves requests only (see the class comment); the trust rule does not rely on it.
        val creators = gateway.creators(roomId)
        if (creators != null && ownServerName != null && creators.none { it.domainName == ownServerName }) {
            skippedByCreators.incrementAndGet()
            return CheckOutcome.SKIPPED
        }
        waitWhilePaused()
        if (stopped.get()) return CheckOutcome.SKIPPED
        requests.incrementAndGet()
        val answer = reader.bridgeInfoEvents(roomId)
        if (answer !is StateAnswer.RateLimited) rateLimitsInRow.set(0)
        val now = clock()
        when (answer) {
            is StateAnswer.Events -> {
                answered()
                val parsed = answer.events.mapNotNull(::parseBridgeInfoEvent)
                val choice = chooseBridgeInfo(parsed, ownServerName)
                if (choice.untrusted > 0) Timber.tag(TAG).i("${choice.untrusted} bridge info events failed the trust rule")
                if (choice.severalTrusted) Timber.tag(TAG).i("a room has bridge info from several bridges")
                val found = choice.candidates.isNotEmpty()
                val ttl = if (found) FOUND_TTL else NONE_TTL
                if (found) foundCount.incrementAndGet() else noneCount.incrementAndGet()
                store.put(roomId, OriginCheck(choice.candidates, now, now + ttl.inWholeMilliseconds))
            }
            StateAnswer.NotReadable -> {
                answered()
                noneCount.incrementAndGet()
                store.put(roomId, OriginCheck(emptyList(), now, now + NOT_READABLE_TTL.inWholeMilliseconds))
            }
            is StateAnswer.RateLimited -> {
                val wait = (answer.retryAfterMs ?: config.defaultRateLimitWaitMs).coerceIn(config.minRateLimitWaitMs, config.maxRateLimitWaitMs)
                rateLimitedUntilMs.accumulateAndGet(now + wait) { a, b -> maxOf(a, b) }
                if (rateLimitsInRow.incrementAndGet() >= config.maxRateLimitsInRow) {
                    rateLimitsInRow.set(0)
                    pause("${config.maxRateLimitsInRow} rate limits")
                }
                return CheckOutcome.RATE_LIMITED
            }
            StateAnswer.TooLarge -> {
                synchronized(queueLock) { tooLarge += roomId }
            }
            is StateAnswer.Failed -> {
                Timber.tag(TAG).w("bridge info request failed: ${answer.status?.let { "HTTP $it" } ?: "no answer"}")
                if (failuresInRow.incrementAndGet() >= config.maxFailuresInRow) {
                    failuresInRow.set(0)
                    pause("${config.maxFailuresInRow} failures")
                }
            }
            StateAnswer.NotSent -> stop()
            // Not a room ID that can go into the URL. Nothing was sent; the room is left alone for this run.
            StateAnswer.Refused -> {
                requests.decrementAndGet()
                synchronized(queueLock) { tooLarge += roomId }
                return CheckOutcome.SKIPPED
            }
        }
        return CheckOutcome.ASKED
    }

    /** After a 429 every slot waits, not only the one that got it; after failures, every slot waits for the pause. */
    private suspend fun waitWhilePaused() {
        while (true) {
            val pausedUntil = pausedUntilMs.value
            val wait = maxOf(rateLimitedUntilMs.get(), pausedUntil) - clock()
            if (wait <= 0) return
            // Ends early when the pause is lowered ([detectAgain]).
            withTimeoutOrNull(wait) { pausedUntilMs.first { it < pausedUntil } }
        }
    }

    private fun answered() {
        failuresInRow.set(0)
        pausesInRow.set(0)
    }

    /** Pauses every request, for longer each time in a row (second M7 audit: no longer a stop for the whole run). */
    private fun pause(why: String) {
        val doublings = pausesInRow.getAndIncrement().coerceAtMost(PAUSE_MAX_DOUBLINGS)
        val pauseMs = (config.failurePauseMs shl doublings).coerceAtMost(config.maxFailurePauseMs)
        pausedUntilMs.value = maxOf(pausedUntilMs.value, clock() + pauseMs)
        Timber.tag(TAG).w("bridge info requests paused for ${pauseMs / 1_000} s after $why")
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
        Timber.tag(TAG).d(
            "bridge info: $made requests, ${foundCount.get()} found, ${noneCount.get()} none, ${skippedByCreators.get()} skipped by creators"
        )
    }
}
