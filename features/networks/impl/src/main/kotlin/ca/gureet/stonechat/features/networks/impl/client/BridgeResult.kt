/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

/** The result of a bridge call. No exception leaves the client, except a coroutine's cancellation. */
internal sealed interface BridgeResult<out T> {
    data class Success<T>(val value: T) : BridgeResult<T>
    data class Failure(val error: BridgeError) : BridgeResult<Nothing>
}

internal inline fun <T, R> BridgeResult<T>.map(transform: (T) -> R): BridgeResult<R> = when (this) {
    is BridgeResult.Success -> BridgeResult.Success(transform(value))
    is BridgeResult.Failure -> this
}

internal fun <T> BridgeResult<T>.getOrNull(): T? = (this as? BridgeResult.Success)?.value

internal sealed interface BridgeError {
    /** No connection, DNS or TLS failure. */
    data object Unreachable : BridgeError

    /** No answer in time. For `display_and_wait` this means "ask again with the same step". */
    data object TimedOut : BridgeError

    /** The bridge refused the Matrix token (`M_MISSING_TOKEN`, `M_UNKNOWN_TOKEN`), or there is no token. */
    data object Unauthorised : BridgeError

    /** `M_FORBIDDEN`: the user may not use this bridge, or the login is not logged in. */
    data class NotAllowed(val message: String?) : BridgeError

    /** `M_NOT_FOUND`: unknown login or login process. */
    data class NotFound(val message: String?) : BridgeError

    /** The bridge rejected the step: `M_BAD_STATE`, `M_NOT_JSON`, `M_BAD_JSON`, `M_INVALID_PARAM`. */
    data class BadStep(val errcode: String?, val message: String?) : BridgeError

    /** `FI.MAU.BRIDGE.MISSING_CLIENT_CAPABILITY`: the flow needs something Stonechat cannot do. */
    data class MissingCapability(val message: String?) : BridgeError

    /** `M_UNRECOGNIZED`, or a plain 404 or 405 without a Matrix error: the bridge has no such endpoint. */
    data object NotSupported : BridgeError

    /** Any other error. [message] is the bridge's `error` text. */
    data class ServerError(val httpStatus: Int, val errcode: String?, val message: String?) : BridgeError

    /** A success status with a body that could not be read, or that lacks what the API requires. */
    data object MalformedAnswer : BridgeError

    /** Not sent: the bridge URL or an ID in the path is not safe to send the token to. */
    data object RefusedRequest : BridgeError
}

internal fun mapBridgeError(httpStatus: Int, error: ErrorDto?): BridgeError {
    val errcode = error?.errcode
    val message = error?.error
    return when (errcode) {
        "M_MISSING_TOKEN", "M_UNKNOWN_TOKEN" -> BridgeError.Unauthorised
        "M_FORBIDDEN" -> BridgeError.NotAllowed(message)
        "M_NOT_FOUND" -> BridgeError.NotFound(message)
        "M_BAD_STATE", "M_NOT_JSON", "M_BAD_JSON", "M_INVALID_PARAM", "M_MISSING_PARAM" -> BridgeError.BadStep(errcode, message)
        "FI.MAU.BRIDGE.MISSING_CLIENT_CAPABILITY" -> BridgeError.MissingCapability(message)
        "M_UNRECOGNIZED" -> BridgeError.NotSupported
        null -> when (httpStatus) {
            401 -> BridgeError.Unauthorised
            404, 405 -> BridgeError.NotSupported
            else -> BridgeError.ServerError(httpStatus, null, message)
        }
        else -> BridgeError.ServerError(httpStatus, errcode, message)
    }
}
