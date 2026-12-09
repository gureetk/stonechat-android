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
    data class NotAllowed(val message: String?, val kind: LoginErrorKind = LoginErrorKind.UNKNOWN) : BridgeError

    /** `M_NOT_FOUND`: unknown login or login process. */
    data class NotFound(val message: String?, val kind: LoginErrorKind = LoginErrorKind.UNKNOWN) : BridgeError

    /** The bridge rejected the step: `M_BAD_STATE`, `M_NOT_JSON`, `M_BAD_JSON`, `M_INVALID_PARAM`. */
    data class BadStep(val errcode: String?, val message: String?, val kind: LoginErrorKind = LoginErrorKind.UNKNOWN) : BridgeError

    /** `FI.MAU.BRIDGE.MISSING_CLIENT_CAPABILITY`: the flow needs something Stonechat cannot do. */
    data class MissingCapability(val message: String?) : BridgeError

    /** `M_UNRECOGNIZED`, or a plain 404 or 405 without a Matrix error: the bridge has no such endpoint. */
    data object NotSupported : BridgeError

    /** Any other error. [message] is the bridge's `error` text. */
    data class ServerError(
        val httpStatus: Int,
        val errcode: String?,
        val message: String?,
        val kind: LoginErrorKind = LoginErrorKind.UNKNOWN,
    ) : BridgeError

    /** A success status with a body that could not be read, or that lacks what the API requires. */
    data object MalformedAnswer : BridgeError

    /** Not sent: the bridge URL or an ID in the path is not safe to send the token to. */
    data object RefusedRequest : BridgeError
}

internal fun mapBridgeError(httpStatus: Int, error: ErrorDto?): BridgeError {
    val errcode = error?.errcode
    val message = error?.error
    val kind = LoginErrorKind.fromWire(error?.loginErrorKindText)
    return when (errcode) {
        "M_MISSING_TOKEN", "M_UNKNOWN_TOKEN" -> BridgeError.Unauthorised
        "M_FORBIDDEN" -> BridgeError.NotAllowed(message, kind)
        "M_NOT_FOUND" -> BridgeError.NotFound(message, kind)
        "M_BAD_STATE", "M_NOT_JSON", "M_BAD_JSON", "M_INVALID_PARAM", "M_MISSING_PARAM" -> BridgeError.BadStep(errcode, message, kind)
        "FI.MAU.BRIDGE.MISSING_CLIENT_CAPABILITY" -> BridgeError.MissingCapability(message)
        "M_UNRECOGNIZED" -> BridgeError.NotSupported
        null -> when (httpStatus) {
            401 -> BridgeError.Unauthorised
            404, 405 -> BridgeError.NotSupported
            else -> BridgeError.ServerError(httpStatus, null, message, kind)
        }
        else -> BridgeError.ServerError(httpStatus, errcode, message, kind)
    }
}

/**
 * M12: why a login failed, as the bridge classifies it (`com.beeper.login_error_kind`, mautrix-go since 2026-12-01).
 * [UNKNOWN] stands for a missing value (older bridges) and for a value this version does not know.
 */
internal enum class LoginErrorKind(val wire: String?) {
    USER_INPUT("user_input"),
    USER_ACCOUNT("user_account"),
    ABANDONED("abandoned"),
    REMOTE_LIMIT("remote_limit"),
    UNSUPPORTED("unsupported"),
    INTERNAL("internal"),
    UNKNOWN(null);

    companion object {
        fun fromWire(value: String?): LoginErrorKind = entries.firstOrNull { it.wire != null && it.wire == value } ?: UNKNOWN
    }
}

/** Error codes of mautrix-go's provisioning API that the login screen words on their own. */
internal object LoginErrorCodes {
    /** 403: the user has as many logins on this bridge as its config allows. */
    const val TOO_MANY_LOGINS = "FI.MAU.BRIDGE.TOO_MANY_LOGINS"

    /** 410: the process was started before the bridge restarted, and is gone. */
    const val LOGIN_LOST = "FI.MAU.BRIDGE.LOGIN_LOST"

    /** 410: a step was submitted to a process that has already finished. */
    const val LOGIN_ALREADY_FINISHED = "FI.MAU.BRIDGE.LOGIN_ALREADY_FINISHED"

    /** 410, mautrix-go `main` since 2026-11: the process was cancelled or ran past its 30 minutes. */
    const val LOGIN_CANCELLED = "FI.MAU.BRIDGE.LOGIN_CANCELLED"
    const val LOGIN_TIMED_OUT = "FI.MAU.BRIDGE.LOGIN_TIMED_OUT"
}
