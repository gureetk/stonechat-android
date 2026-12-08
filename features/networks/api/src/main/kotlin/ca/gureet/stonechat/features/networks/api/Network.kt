/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId

/** One bridge on the user's homeserver. */
data class Network(
    /** Base URL of the bridge, as the homeserver's well-known file lists it. The registry's key for the bridge. */
    val bridgeUrl: String,
    /** The bridge's `network_id`, for example `whatsapp`. Falls back to the bridge's host when the bridge never answered. */
    val networkId: String,
    /** Display name, for example "WhatsApp". */
    val name: String,
    /** The network's icon, an `mxc://` URL. */
    val iconMxcUrl: String?,
    /** The network's web site. */
    val networkUrl: String?,
    val botUserId: UserId?,
    val commandPrefix: String?,
    /** The user's management room with the bot, when the bridge reports one. */
    val managementRoomId: RoomId?,
    val loginFlows: List<NetworkLoginFlow>,
    val logins: List<NetworkLogin>,
    val reachability: BridgeReachability,
    /**
     * M7: the bridge's `beeper_bridge_type`, for example `whatsapp` or `beeper.com/dummy`. bridgev2 writes it, not
     * [networkId], as `protocol.id` in a room's bridge info, so bridge info is matched against both.
     */
    val bridgeType: String? = null,
)

/** A way to log in to a network. */
data class NetworkLoginFlow(
    val id: String,
    val name: LocalizedText,
    val description: LocalizedText?,
    /** Client capabilities the flow needs, as the bridge names them. */
    val requiredCapabilities: List<String>,
    /** False when the flow needs a capability Stonechat does not have yet. The flow is kept so screens can say so. */
    val isSupported: Boolean,
)

/** A text from a bridge. [text] is always ready to show. [key] and [params] allow a translation later. */
data class LocalizedText(
    val text: String,
    val key: String? = null,
    val params: Map<String, String> = emptyMap(),
)

/** One account of the user on a network. */
data class NetworkLogin(
    val id: String,
    /** The account's name on the network. May be a phone number: never log it. */
    val name: String,
    val profile: RemoteProfile,
    val state: LoginState,
    /** The bridge's message or error text for [state], if any. */
    val stateMessage: String?,
    /** The bridge's personal space for this login. Null until the bridge has made it. */
    val spaceRoomId: RoomId?,
) {
    // The ID, name, profile and state message can hold a phone number or an email: keep them out of logs.
    override fun toString() = "NetworkLogin(state=$state, spaceRoomId=$spaceRoomId, id=<redacted>, name=<redacted>)"
}

/** The user's profile on the remote network. Personal data: never log it. */
data class RemoteProfile(
    val phone: String? = null,
    val email: String? = null,
    val username: String? = null,
    val name: String? = null,
    val avatarMxcUrl: String? = null,
) {
    override fun toString() = "RemoteProfile(<redacted>)"
}

/** The state of a login, from the bridge's `state_event`. */
sealed interface LoginState {
    data object Connecting : LoginState
    data object Connected : LoginState
    data object TransientDisconnect : LoginState
    data object BadCredentials : LoginState
    data object UnknownError : LoginState
    data class Unknown(val value: String) : LoginState

    companion object {
        fun fromStateEvent(value: String?): LoginState = when (value) {
            "CONNECTING" -> Connecting
            "CONNECTED" -> Connected
            "TRANSIENT_DISCONNECT" -> TransientDisconnect
            "BAD_CREDENTIALS" -> BadCredentials
            "UNKNOWN_ERROR" -> UnknownError
            else -> Unknown(value.orEmpty())
        }
    }
}

/** What the last refresh learned about a bridge. */
enum class BridgeReachability {
    /** The bridge answered. */
    REACHABLE,

    /** Loaded from the saved state, not asked yet since the app started. */
    NOT_CHECKED,

    /** The bridge could not be reached, or did not answer in time. Data shown is from earlier. */
    UNREACHABLE,

    /** The bridge refused the user's Matrix token. */
    UNAUTHORISED,

    /** The bridge does not let this user log in (`M_FORBIDDEN`). */
    NOT_ALLOWED,

    /** The bridge answered with an error or an answer that could not be read. */
    ERROR,
}

/** What the inbox shows on a room of a network. */
data class NetworkBadge(
    val networkId: String,
    val name: String,
    val iconMxcUrl: String?,
)

/** The outcome of [BridgeRegistry.refresh]. */
data class RefreshResult(
    val discovery: DiscoveryOutcome,
    /** Bridges the homeserver lists. */
    val bridgeCount: Int = 0,
    /** Bridges that answered `whoami` in this refresh. */
    val reachableBridgeCount: Int = 0,
    /** Bridge spaces joined in this refresh. Their chats are accepted in a later refresh, once sync has delivered the space. */
    val spacesJoined: Int = 0,
    /** Bridge spaces the user has no room info for yet, because sync has not delivered the invite. */
    val spacesPending: Int = 0,
    /** Chats of bridge spaces accepted in this refresh. */
    val invitesAccepted: Int = 0,
    /** Chats of bridge spaces still only invited, left for the next refresh. */
    val invitesRemaining: Int = 0,
    /** True when the refresh was cancelled before it finished. */
    val cancelled: Boolean = false,
    /** True when the user's joined rooms could not be read, so invites in joined bridge spaces were not checked. */
    val joinedRoomsUnavailable: Boolean = false,
    /** Joined bridge spaces whose rooms the SDK has not listed yet since the app started, so their invites were not checked. */
    val spacesWaitingForRooms: Int = 0,
    /** Logins on reachable bridges for which the bridge has not made a space yet (it does once the login connects). */
    val loginsWithoutSpace: Int = 0,
    /** Rooms of joined bridge spaces whose invite sync has not delivered yet (no membership, or no inviter yet). */
    val chatsWaitingForInvite: Int = 0,
) {
    /**
     * True when calling [BridgeRegistry.refresh] again soon may make progress. Some causes (a space sync never
     * delivers) may not clear on their own, so callers must limit how often and how many times they retry.
     */
    val needsAnotherRefresh: Boolean
        get() = spacesJoined > 0 || spacesPending > 0 || invitesRemaining > 0 || joinedRoomsUnavailable ||
            spacesWaitingForRooms > 0 || loginsWithoutSpace > 0 || chatsWaitingForInvite > 0
}

enum class DiscoveryOutcome {
    /** The homeserver lists at least one bridge. */
    FOUND,

    /** The homeserver answered, and lists no bridge. */
    NONE_PUBLISHED,

    /** No place could be asked (offline, timeout). Known data was kept. */
    COULD_NOT_ASK,
}
