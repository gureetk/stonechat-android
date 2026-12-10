/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

import ca.gureet.stonechat.features.push.api.PushBanner
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import org.junit.Test

/** M8a: the banner's priority (brief decision 7), for every combination of the five inputs. */
class InboxBannersTest {
    /** M8a, and M14's push banner (four values: none and the three banners) between recovery and the full-screen intent. */
    @Test
    fun `the banner follows the priority for every combination of inputs`() {
        var cases = 0
        val pushBanners = listOf(null) + PushBanner.entries
        for (isOnline in listOf(true, false)) {
            for (recoveryState in RecoveryState.entries) {
                for (dismissed in listOf(true, false)) {
                    for (fullScreen in listOf(true, false)) {
                        for (battery in listOf(true, false)) {
                            for (push in pushBanners) {
                                val expected = when {
                                    !isOnline -> InboxBanner.OFFLINE
                                    !dismissed && recoveryState == RecoveryState.INCOMPLETE -> InboxBanner.CONFIRM_RECOVERY_KEY
                                    !dismissed && recoveryState == RecoveryState.DISABLED -> InboxBanner.SET_UP_RECOVERY
                                    push == PushBanner.NotSetUp -> InboxBanner.PUSH_NOT_SET_UP
                                    push == PushBanner.NotificationsOff -> InboxBanner.PUSH_NOTIFICATIONS_OFF
                                    push == PushBanner.DistributorGone -> InboxBanner.PUSH_DISTRIBUTOR_GONE
                                    fullScreen -> InboxBanner.FULL_SCREEN_INTENT
                                    battery -> InboxBanner.BATTERY_OPTIMIZATION
                                    else -> null
                                }
                                val actual = InboxBanners.pick(
                                    isOnline = isOnline,
                                    recoveryState = recoveryState,
                                    securityBannerDismissed = dismissed,
                                    showFullScreenIntentBanner = fullScreen,
                                    showBatteryOptimizationBanner = battery,
                                    pushBanner = push,
                                )
                                assertWithMessage(
                                    "online=$isOnline recovery=$recoveryState dismissed=$dismissed fullScreen=$fullScreen battery=$battery push=$push"
                                )
                                    .that(actual)
                                    .isEqualTo(expected)
                                cases++
                            }
                        }
                    }
                }
            }
        }
        // 2 x 5 recovery states x 2 x 2 x 2 x 4 push values.
        assertWithMessage("cases").that(cases).isEqualTo(2 * RecoveryState.entries.size * 8 * 4)
    }

    @Test
    fun `only the push banners open the setup screen`() {
        val push = setOf(InboxBanner.PUSH_NOT_SET_UP, InboxBanner.PUSH_NOTIFICATIONS_OFF, InboxBanner.PUSH_DISTRIBUTOR_GONE)
        InboxBanner.entries.forEach { banner ->
            assertWithMessage(banner.name).that(banner.isPush).isEqualTo(banner in push)
        }
    }

    @Test
    fun `only the offline banner cannot be dismissed`() {
        InboxBanner.entries.forEach { banner ->
            assertWithMessage(banner.name).that(banner.isDismissible).isEqualTo(banner != InboxBanner.OFFLINE)
        }
    }

    @Test
    fun `the recovery states that show nothing, as in Element`() {
        for (state in listOf(RecoveryState.WAITING_FOR_SYNC, RecoveryState.UNKNOWN, RecoveryState.ENABLED)) {
            assertWithMessage(state.name).that(
                InboxBanners.pick(
                    isOnline = true,
                    recoveryState = state,
                    securityBannerDismissed = false,
                    showFullScreenIntentBanner = false,
                    showBatteryOptimizationBanner = false,
                )
            ).isNull()
        }
    }
}
