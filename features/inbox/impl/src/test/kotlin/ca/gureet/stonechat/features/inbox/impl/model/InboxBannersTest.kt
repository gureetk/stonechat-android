/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import org.junit.Test

/** M8a: the banner's priority (brief decision 7), for every combination of the five inputs. */
class InboxBannersTest {
    @Test
    fun `the banner follows the priority for every combination of inputs`() {
        var cases = 0
        for (isOnline in listOf(true, false)) {
            for (recoveryState in RecoveryState.entries) {
                for (dismissed in listOf(true, false)) {
                    for (fullScreen in listOf(true, false)) {
                        for (battery in listOf(true, false)) {
                            val expected = when {
                                !isOnline -> InboxBanner.OFFLINE
                                !dismissed && recoveryState == RecoveryState.INCOMPLETE -> InboxBanner.CONFIRM_RECOVERY_KEY
                                !dismissed && recoveryState == RecoveryState.DISABLED -> InboxBanner.SET_UP_RECOVERY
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
                            )
                            assertWithMessage("online=$isOnline recovery=$recoveryState dismissed=$dismissed fullScreen=$fullScreen battery=$battery")
                                .that(actual)
                                .isEqualTo(expected)
                            cases++
                        }
                    }
                }
            }
        }
        // 2 x 5 recovery states x 2 x 2 x 2.
        assertWithMessage("cases").that(cases).isEqualTo(2 * RecoveryState.entries.size * 8)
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
