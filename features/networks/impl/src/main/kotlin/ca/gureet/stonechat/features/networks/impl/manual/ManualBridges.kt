/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.manual

import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.sanitizeBridgeUrl
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import timber.log.Timber

private const val TAG = "StonechatBridges"
internal const val MANUAL_BRIDGES_FILE_VERSION = 1
internal const val MANUAL_BRIDGES_FILE_NAME = "stonechat-manual-bridges.json"
internal const val MAX_MANUAL_BRIDGES = 10

/** The outcome of [ManualBridges.add]. */
internal sealed interface AddBridgeResult {
    data class Added(val bridgeUrl: String, val networkName: String?) : AddBridgeResult

    /** Not an https URL without user info, query or fragment. Nothing was sent. */
    data object InvalidAddress : AddBridgeResult

    /** The homeserver already lists it, or it was added before. Nothing was sent. */
    data object AlreadyListed : AddBridgeResult

    /** [MAX_MANUAL_BRIDGES] are already added. Nothing was sent. */
    data object TooMany : AddBridgeResult

    /** The bridge's `whoami` names another homeserver. Not saved. */
    data object OtherHomeserver : AddBridgeResult

    /** The address answered, but not like a bridgev2 bridge, or with an error. Not saved. */
    data class Failed(val error: BridgeError) : AddBridgeResult
}

/**
 * Bridge addresses the user typed in by hand (owner decision, 2026-12-07), for homeservers that do not publish
 * `/.well-known/matrix/mautrix`. They are allowed to receive the user's Matrix token like the published ones,
 * so they must be https, and one is kept only after its `whoami` answered as a bridgev2 bridge for the user's own
 * homeserver. Saved per session in the files directory; only URLs, no tokens.
 *
 * Every change is pushed into [discovered], which the provisioning client checks before it sends anything.
 */
internal class ManualBridges(
    private val file: SmallJsonFile<ManualBridgesFileDto>?,
    private val discovered: DiscoveredBridges,
    /** The server name of the user's Matrix ID. A bridge whose `whoami` names another homeserver is refused. */
    private val serverName: String?,
) {
    private val mutex = Mutex()
    private var loaded = false
    private val state = MutableStateFlow<List<String>>(emptyList())

    /** The saved addresses, once loaded. */
    val bridgeUrls: StateFlow<List<String>> = state.asStateFlow()

    /** The saved addresses, loading them first if needed. */
    suspend fun urls(): List<String> = mutex.withLock {
        ensureLoaded()
        state.value
    }

    /**
     * Checks [address] with one `whoami` and keeps it when the answer is a usable bridgev2 `whoami` for the user's own
     * homeserver. The caller must have shown the user that their Matrix token will be sent to the address.
     * Only one add runs at a time.
     */
    suspend fun add(address: String, whoami: suspend (String) -> BridgeResult<Whoami>, isPublished: (String) -> Boolean): AddBridgeResult =
        mutex.withLock {
            ensureLoaded()
            val url = sanitizeBridgeUrl(address, allowCleartext = false) ?: return@withLock AddBridgeResult.InvalidAddress
            if (url in state.value || isPublished(url)) return@withLock AddBridgeResult.AlreadyListed
            if (state.value.size >= MAX_MANUAL_BRIDGES) return@withLock AddBridgeResult.TooMany
            // Allowed only for this check. Taken away again unless the bridge passes.
            discovered.setManual(state.value + url)
            val result = try {
                whoami(url)
            } finally {
                discovered.setManual(state.value)
            }
            when (result) {
                is BridgeResult.Failure -> AddBridgeResult.Failed(result.error)
                is BridgeResult.Success -> {
                    val homeserver = result.value.homeserver
                    if (homeserver.isNullOrBlank() || serverName == null || !homeserver.equals(serverName, ignoreCase = true)) {
                        Timber.tag(TAG).w("manual bridge refused: it serves another homeserver")
                        AddBridgeResult.OtherHomeserver
                    } else {
                        setAndSave(state.value + url)
                        AddBridgeResult.Added(url, result.value.networkName)
                    }
                }
            }
        }

    suspend fun remove(bridgeUrl: String) = mutex.withLock {
        ensureLoaded()
        if (bridgeUrl in state.value) setAndSave(state.value - bridgeUrl)
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val dto = file?.read()
        val urls = if (dto != null && dto.version == MANUAL_BRIDGES_FILE_VERSION) {
            dto.bridges.mapNotNull { sanitizeBridgeUrl(it, allowCleartext = false) }.distinct().take(MAX_MANUAL_BRIDGES)
        } else {
            emptyList()
        }
        state.value = urls
        discovered.setManual(urls)
    }

    private suspend fun setAndSave(urls: List<String>) {
        state.value = urls
        discovered.setManual(urls)
        file?.write { ManualBridgesFileDto(MANUAL_BRIDGES_FILE_VERSION, urls) }
    }
}

@Serializable
internal data class ManualBridgesFileDto(
    val version: Int = 0,
    val bridges: List<String> = emptyList(),
)
