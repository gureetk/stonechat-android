/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworkLogin
import ca.gureet.stonechat.features.networks.api.NetworkLoginFlow
import ca.gureet.stonechat.features.networks.api.RemoteProfile
import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.client.toUserIdOrNull
import ca.gureet.stonechat.features.networks.impl.discovery.sanitizeBridgeUrl
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

private const val TAG = "StonechatBridges"
internal const val REGISTRY_FILE_VERSION = 1
internal const val REGISTRY_FILE_NAME = "stonechat-bridges.json"

/** Larger files are not read (the registry is a cache, rebuilt by the next refresh). Real files are a few hundred KiB. */
internal const val REGISTRY_MAX_FILE_BYTES = 16L * 1024L * 1024L

/** What the registry saves, so that badges are there on a cold start. No tokens. */
internal data class RegistrySnapshot(
    val networks: List<Network>,
    val hiddenRoomIds: Set<RoomId>,
    val botUserIds: Set<UserId>,
    /** Bridge space ID to the rooms under it. The room-to-network index is built from this and [networks]. */
    val spaceRooms: Map<RoomId, List<RoomId>>,
    /** M7: rooms inside the bots' nested spaces. Saved under keys that a file from M3 or M4 lacks, so it loads as empty. */
    val nested: NestedIndex = NestedIndex(),
)

/**
 * Saves the registry to a versioned JSON file in the session's cache directory.
 * The file holds remote account names, which may be phone numbers: it stays in app-private storage and is never logged.
 * A file that cannot be read, or has another version, is ignored. A saved bridge URL that would not pass discovery
 * now (for example `http://` in a release build) is dropped on load.
 *
 * Saves run one at a time and are not stopped half way by cancellation. Each writes a temporary file and renames it
 * over the old one, so the old file stays whole if a save fails.
 */
internal class BridgeRegistryStore(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher,
    private val allowCleartext: Boolean,
) {
    private val writeMutex = Mutex()

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    suspend fun load(): RegistrySnapshot? = withContext(ioDispatcher) {
        try {
            if (!file.exists()) return@withContext null
            if (file.length() > REGISTRY_MAX_FILE_BYTES) {
                Timber.tag(TAG).w("saved registry is larger than ${REGISTRY_MAX_FILE_BYTES / 1024 / 1024} MiB, ignored")
                return@withContext null
            }
            val dto = json.decodeFromString(RegistryFileDto.serializer(), file.readText())
            if (dto.version != REGISTRY_FILE_VERSION) {
                Timber.tag(TAG).d("saved registry has version ${dto.version}, ignored")
                return@withContext null
            }
            dto.toSnapshot(allowCleartext)
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // Whatever is wrong with a cache file, it is ignored: it must never stop the app.
            Timber.tag(TAG).w("saved registry could not be read: ${e.javaClass.simpleName}")
            null
        }
    }

    suspend fun save(snapshot: RegistrySnapshot): Unit = save { snapshot }

    /**
     * Takes the snapshot only once it is this save's turn to write, so that saves that queued up out of order
     * still leave the newest state on disk.
     */
    suspend fun save(snapshot: suspend () -> RegistrySnapshot): Unit = withContext(ioDispatcher + NonCancellable) {
        writeMutex.withLock { write(snapshot()) }
    }

    private fun write(snapshot: RegistrySnapshot) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(RegistryFileDto.serializer(), snapshot.toDto()))
            // On Android (and Linux) a rename replaces the target in one step. If it fails, the old file is kept.
            if (!tmp.renameTo(file)) {
                tmp.delete()
                Timber.tag(TAG).w("registry could not be saved: rename failed")
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // A cache that cannot be written is only a cache: never stop the app for it.
            Timber.tag(TAG).w("registry could not be saved: ${e.javaClass.simpleName}")
        }
    }
}

@Serializable
internal data class RegistryFileDto(
    val version: Int = 0,
    val networks: List<NetworkFileDto> = emptyList(),
    @SerialName("hidden_room_ids") val hiddenRoomIds: List<String> = emptyList(),
    @SerialName("bot_user_ids") val botUserIds: List<String> = emptyList(),
    @SerialName("space_rooms") val spaceRooms: Map<String, List<String>> = emptyMap(),
    // M7. Version 1 is kept: a file without these keys (M3, M4) reads them as empty, and an older app ignores them.
    @SerialName("nested_rooms") val nestedRooms: Map<String, String> = emptyMap(),
    @SerialName("nested_spaces") val nestedSpaces: Map<String, String> = emptyMap(),
    // M7 audit fixes: per network (`not_badged`, one list for every network, is no longer read; the next walk rebuilds it).
    @SerialName("not_badged_by_network") val notBadged: Map<String, List<String>> = emptyMap(),
)

@Serializable
internal data class NetworkFileDto(
    @SerialName("bridge_url") val bridgeUrl: String,
    @SerialName("network_id") val networkId: String,
    val name: String,
    @SerialName("icon") val iconMxcUrl: String? = null,
    @SerialName("network_url") val networkUrl: String? = null,
    @SerialName("bridge_type") val bridgeType: String? = null,
    @SerialName("bot") val botUserId: String? = null,
    @SerialName("command_prefix") val commandPrefix: String? = null,
    @SerialName("management_room") val managementRoomId: String? = null,
    @SerialName("login_flows") val loginFlows: List<LoginFlowFileDto> = emptyList(),
    val logins: List<LoginFileDto> = emptyList(),
)

@Serializable
internal data class TextFileDto(
    val text: String,
    val key: String? = null,
    val params: Map<String, String> = emptyMap(),
)

@Serializable
internal data class LoginFlowFileDto(
    val id: String,
    val name: TextFileDto,
    val description: TextFileDto? = null,
    @SerialName("required_capabilities") val requiredCapabilities: List<String> = emptyList(),
    val supported: Boolean = true,
)

@Serializable
internal data class LoginFileDto(
    val id: String,
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val username: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    val avatar: String? = null,
    val state: String = "",
    @SerialName("state_message") val stateMessage: String? = null,
    @SerialName("space_room") val spaceRoomId: String? = null,
)

private fun RegistrySnapshot.toDto() = RegistryFileDto(
    version = REGISTRY_FILE_VERSION,
    networks = networks.map { it.toDto() },
    hiddenRoomIds = hiddenRoomIds.map { it.value }.sorted(),
    botUserIds = botUserIds.map { it.value }.sorted(),
    spaceRooms = spaceRooms.entries.associate { (space, rooms) -> space.value to rooms.map { it.value } },
    nestedRooms = nested.rooms.entries.associate { (room, networkId) -> room.value to networkId },
    nestedSpaces = nested.spaces.entries.associate { (space, networkId) -> space.value to networkId },
    notBadged = nested.notBadged.mapValues { (_, rooms) -> rooms.map { it.value } },
)

private fun RegistryFileDto.toSnapshot(allowCleartext: Boolean) = RegistrySnapshot(
    networks = networks.mapNotNull { network ->
        sanitizeBridgeUrl(network.bridgeUrl, allowCleartext)?.let { network.copy(bridgeUrl = it).toNetwork() }
    },
    hiddenRoomIds = hiddenRoomIds.mapNotNull { it.toRoomIdOrNull() }.toSet(),
    botUserIds = botUserIds.mapNotNull { it.toUserIdOrNull() }.toSet(),
    spaceRooms = spaceRooms.entries.mapNotNull { (space, rooms) ->
        space.toRoomIdOrNull()?.let { it to rooms.mapNotNull { room -> room.toRoomIdOrNull() } }
    }.toMap(),
    nested = NestedIndex(
        rooms = nestedRooms.entries.mapNotNull { (room, networkId) -> room.toRoomIdOrNull()?.let { it to networkId } }.toMap(),
        spaces = nestedSpaces.entries.mapNotNull { (space, networkId) -> space.toRoomIdOrNull()?.let { it to networkId } }.toMap(),
        notBadged = notBadged.mapValues { (_, rooms) -> rooms.mapNotNull { it.toRoomIdOrNull() }.toSet() },
    ),
)

private fun LocalizedText.toDto() = TextFileDto(text = text, key = key, params = params)

private fun TextFileDto.toText() = LocalizedText(text = text, key = key, params = params)

private fun LoginState.toWire(): String = when (this) {
    LoginState.Connecting -> "CONNECTING"
    LoginState.Connected -> "CONNECTED"
    LoginState.TransientDisconnect -> "TRANSIENT_DISCONNECT"
    LoginState.BadCredentials -> "BAD_CREDENTIALS"
    LoginState.UnknownError -> "UNKNOWN_ERROR"
    is LoginState.Unknown -> value
}

private fun Network.toDto() = NetworkFileDto(
    bridgeUrl = bridgeUrl,
    networkId = networkId,
    name = name,
    iconMxcUrl = iconMxcUrl,
    networkUrl = networkUrl,
    bridgeType = bridgeType,
    botUserId = botUserId?.value,
    commandPrefix = commandPrefix,
    managementRoomId = managementRoomId?.value,
    loginFlows = loginFlows.map { flow ->
        LoginFlowFileDto(
            id = flow.id,
            name = flow.name.toDto(),
            description = flow.description?.toDto(),
            requiredCapabilities = flow.requiredCapabilities,
            supported = flow.isSupported,
        )
    },
    logins = logins.map { login ->
        LoginFileDto(
            id = login.id,
            name = login.name,
            phone = login.profile.phone,
            email = login.profile.email,
            username = login.profile.username,
            profileName = login.profile.name,
            avatar = login.profile.avatarMxcUrl,
            state = login.state.toWire(),
            stateMessage = login.stateMessage,
            spaceRoomId = login.spaceRoomId?.value,
        )
    },
)

private fun NetworkFileDto.toNetwork() = Network(
    bridgeUrl = bridgeUrl,
    networkId = networkId,
    name = name,
    iconMxcUrl = iconMxcUrl,
    networkUrl = networkUrl,
    botUserId = botUserId?.toUserIdOrNull(),
    bridgeType = bridgeType,
    commandPrefix = commandPrefix,
    managementRoomId = managementRoomId?.toRoomIdOrNull(),
    loginFlows = loginFlows.map { flow ->
        NetworkLoginFlow(
            id = flow.id,
            name = flow.name.toText(),
            description = flow.description?.toText(),
            requiredCapabilities = flow.requiredCapabilities,
            isSupported = flow.supported,
        )
    },
    logins = logins.map { login ->
        NetworkLogin(
            id = login.id,
            name = login.name,
            profile = RemoteProfile(
                phone = login.phone,
                email = login.email,
                username = login.username,
                name = login.profileName,
                avatarMxcUrl = login.avatar,
            ),
            state = LoginState.fromStateEvent(login.state),
            stateMessage = login.stateMessage,
            spaceRoomId = login.spaceRoomId?.toRoomIdOrNull(),
        )
    },
    reachability = BridgeReachability.NOT_CHECKED,
)
