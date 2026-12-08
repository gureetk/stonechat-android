/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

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
    ;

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
        if (showFullScreenIntentBanner) return InboxBanner.FULL_SCREEN_INTENT
        if (showBatteryOptimizationBanner) return InboxBanner.BATTERY_OPTIMIZATION
        return null
    }
}
