/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

import ca.gureet.stonechat.features.push.api.PushBanner
import io.element.android.libraries.matrix.api.encryption.RecoveryState

/**
 * M8a: the one banner at the top of the inbox, in priority order (brief decision 7). Element's other two banners (a new
 * notification sound, swipe the avatar to switch account) are left out.
 */
enum class InboxBanner {
    /** "Waiting for network": no button, cannot be dismissed. */
    OFFLINE,

    /** Element's `RecoveryKeyConfirmation`: recovery state INCOMPLETE. */
    CONFIRM_RECOVERY_KEY,

    /** Element's `SetUpRecovery`: recovery state DISABLED. */
    SET_UP_RECOVERY,

    /** Element's full-screen-intent banner (calls). There is no banner for the notification permission itself (M14). */
    FULL_SCREEN_INTENT,

    BATTERY_OPTIMIZATION,

    /** M14: "Notifications are not set up", with "Set up". After the recovery banners, before the full-screen-intent one. */
    PUSH_NOT_SET_UP,

    /** M14: "Notifications are off" (the permission). */
    PUSH_NOTIFICATIONS_OFF,

    /** M14: "Your notification app is gone" (the distributor was uninstalled). */
    PUSH_DISTRIBUTOR_GONE,
    ;

    /** M14: the push banners open the "Set up notifications" screen. */
    val isPush: Boolean get() = this == PUSH_NOT_SET_UP || this == PUSH_NOTIFICATIONS_OFF || this == PUSH_DISTRIBUTOR_GONE

    /** Dismissing a security banner lasts for the session; the permission banners keep their own dismissal (Element's). */
    val isDismissible: Boolean get() = this != OFFLINE
}

object InboxBanners {
    /**
     * Picks the banner to show, or null. The recovery rule is Element's `RoomListPresenter.calculateBannerState`:
     * DISABLED is "set up recovery", INCOMPLETE is "confirm the recovery key", every other state shows nothing, and a
     * dismissed security banner shows nothing until the next start.
     */
    fun pick(
        isOnline: Boolean,
        recoveryState: RecoveryState,
        securityBannerDismissed: Boolean,
        showFullScreenIntentBanner: Boolean,
        showBatteryOptimizationBanner: Boolean,
        // M14: the push status's banner, already null when dismissed for this session or after "Not now".
        pushBanner: PushBanner? = null,
    ): InboxBanner? {
        if (!isOnline) return InboxBanner.OFFLINE
        if (!securityBannerDismissed) {
            when (recoveryState) {
                RecoveryState.INCOMPLETE -> return InboxBanner.CONFIRM_RECOVERY_KEY
                RecoveryState.DISABLED -> return InboxBanner.SET_UP_RECOVERY
                RecoveryState.WAITING_FOR_SYNC,
                RecoveryState.UNKNOWN,
                RecoveryState.ENABLED -> Unit
            }
        }
        when (pushBanner) {
            PushBanner.NotSetUp -> return InboxBanner.PUSH_NOT_SET_UP
            PushBanner.NotificationsOff -> return InboxBanner.PUSH_NOTIFICATIONS_OFF
            PushBanner.DistributorGone -> return InboxBanner.PUSH_DISTRIBUTOR_GONE
            null -> Unit
        }
        if (showFullScreenIntentBanner) return InboxBanner.FULL_SCREEN_INTENT
        if (showBatteryOptimizationBanner) return InboxBanner.BATTERY_OPTIMIZATION
        return null
    }
}
