/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import kotlinx.collections.immutable.ImmutableList
import java.security.MessageDigest

data class NetworksListState(
    val connected: ImmutableList<NetworkRow>,
    val needsAttention: ImmutableList<NetworkRow>,
    val available: ImmutableList<NetworkRow>,
    val isRefreshing: Boolean,
    /** What to show when there is no network at all. */
    val emptyReason: EmptyReason?,
    /** The row whose actions are shown in a sheet. */
    val selectedRow: NetworkRow?,
    val dialog: NetworksDialog?,
    val eventSink: (NetworksListEvent) -> Unit,
)

enum class EmptyReason { LOADING, NONE_PUBLISHED, COULD_NOT_ASK }

/**
 * One row: a login of a network (Connected, Needs attention), or a network without a login (Available, or
 * Needs attention when the bridge cannot be used). Holds the remote account's name, which may be a phone number:
 * kept out of `toString`.
 */
data class NetworkRow(
    val bridgeUrl: String,
    val networkId: String,
    val networkName: String,
    val iconMxcUrl: String?,
    /** The login's ID on the bridge, or null for a network row. */
    val loginId: String?,
    /** The account's name on the network. Personal data. */
    val accountName: String?,
    val status: RowStatus,
    /** True when the bridge offers a way to sign in that Stonechat supports. */
    val canConnect: Boolean,
    /** True for a bridge the user added by hand. */
    val isManual: Boolean,
) {
    /**
     * Identifies the row in the list. A hash, because list keys can end up in error messages and saved state, and a
     * login ID can be a phone number.
     */
    val key: String = rowKey(bridgeUrl, loginId)

    override fun toString() = "NetworkRow(networkId=$networkId, status=$status, isManual=$isManual, login=<redacted>)"
}

private fun rowKey(bridgeUrl: String, loginId: String?): String {
    val digest = MessageDigest.getInstance("SHA-256").digest("$bridgeUrl\u0000${loginId.orEmpty()}".toByteArray())
    return digest.take(12).joinToString("") { "%02x".format(it) }
}

enum class RowStatus {
    /** Available, nothing connected. */
    NOT_CONNECTED,
    CONNECTED,
    CONNECTING,
    RECONNECTING,

    /** The network signed the account out. */
    SIGNED_OUT,

    /** The bridge reports an error for the login. */
    LOGIN_ERROR,
    UNREACHABLE,

    /** The bridge refused the user's Matrix token. */
    UNAUTHORISED,

    /** The bridge does not let this user log in. */
    NOT_ALLOWED,

    /** The bridge answered with an error or an answer that could not be read. */
    BRIDGE_ERROR,
}

sealed interface NetworksDialog {
    data class ConfirmDisconnect(val row: NetworkRow) : NetworksDialog

    /** Typing a bridge's address. [error] is shown under the field. */
    data class EnterBridgeAddress(val address: String = "", val error: AddressError? = null) : NetworksDialog

    /** The Matrix token will be sent to [bridgeUrl]: the user confirms first. */
    data class ConfirmBridgeAddress(val bridgeUrl: String) : NetworksDialog

    data object Working : NetworksDialog

    data class Error(val kind: NetworksError) : NetworksDialog
}

enum class AddressError { NOT_HTTPS_URL, ALREADY_LISTED, TOO_MANY }

enum class NetworksError {
    CANNOT_REACH,
    SIGN_IN_REFUSED,
    NOT_ALLOWED,
    NOT_A_BRIDGE,
    OTHER_HOMESERVER,
    DISCONNECT_FAILED,
    UNKNOWN,
}

sealed interface NetworksListEvent {
    data object Refresh : NetworksListEvent
    data class SelectRow(val row: NetworkRow) : NetworksListEvent
    data object CloseSheet : NetworksListEvent
    data class AskDisconnect(val row: NetworkRow) : NetworksListEvent
    data class Disconnect(val row: NetworkRow) : NetworksListEvent
    data class RemoveBridge(val row: NetworkRow) : NetworksListEvent
    data object AddBridge : NetworksListEvent
    data class SubmitBridgeAddress(val address: String) : NetworksListEvent
    data class ConfirmBridgeAddress(val bridgeUrl: String) : NetworksListEvent
    data object CloseDialog : NetworksListEvent
}
