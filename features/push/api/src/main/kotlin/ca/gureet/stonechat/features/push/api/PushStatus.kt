/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.api

/**
 * M14: whether Stonechat's notifications can arrive, worked out in one place (the push module's calculator) and drawn in three:
 * the inbox banner, the Delivery card of the Notifications screen and the second line of the Settings row.
 *
 * Nothing here ever carries an endpoint or a topic URL: those let anyone who holds them send pushes to the phone. A gateway is
 * known by its host name only.
 */
sealed interface PushStatus {
    /** No distributor app is installed, or none has been chosen yet. */
    data object NotSetUp : PushStatus

    /** A registration is running (at start-up or after "Check again"). */
    data object Registering : PushStatus

    /**
     * Registered: the homeserver has a pusher for this phone.
     *
     * @param distributorName the distributor app's own label, such as "ntfy".
     * @param gateway the Matrix push gateway the homeserver sends through, or null if none is stored.
     */
    data class Active(val distributorName: String, val gateway: GatewayKind?) : PushStatus

    data class Problem(val reason: PushProblem) : PushStatus
}

/** The Matrix push gateway the homeserver sends to, by host name only. */
sealed interface GatewayKind {
    val host: String

    /** Not the public gateway: the distributor's server has its own Matrix gateway (a self-hosted ntfy, or ntfy.sh). */
    data class Own(override val host: String) : GatewayKind

    /** The fallback, matrix.gateway.unifiedpush.org (or the enterprise default). */
    data class Public(override val host: String) : GatewayKind
}

enum class PushProblem {
    /** The session is not verified yet; Element registers no pusher before that. */
    NotVerified,

    /** Android 13 and later: notifications are off for the app. */
    PermissionDenied,

    /** The distributor this session registered with is not installed any more. */
    DistributorRemoved,

    /** The homeserver refused the pusher. */
    HomeserverRejected,

    /** "Never use the public gateway" is on and the push server could not be reached to ask for its gateway. */
    GatewayUnreachable,

    /** "Never use the public gateway" is on and the push server has no Matrix gateway. */
    NoOwnGateway,

    Unknown,

    /**
     * "Never use the public gateway" refused a registration, but the pusher registered earlier could not be removed from the
     * homeserver (offline, for example), so pushes may still go through the public gateway. The next start tries again.
     */
    EarlierPusherNotRemoved,
}

/** The inbox banner for push, when one is due. */
enum class PushBanner {
    /** "Notifications are not set up". */
    NotSetUp,

    /** "Notifications are off" (the permission). */
    NotificationsOff,

    /** "Your notification app is gone". */
    DistributorGone,
}
