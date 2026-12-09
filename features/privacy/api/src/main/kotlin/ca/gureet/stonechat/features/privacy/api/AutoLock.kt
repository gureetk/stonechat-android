/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.api

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * M13b: how long the app may stay in the background before it locks (brief decision 8). Applies only while a PIN is set.
 * The order is the order of the choices on screen. Stored by [name]: never rename an entry.
 */
enum class AutoLock(val delay: Duration) {
    Immediately(Duration.ZERO),
    Seconds30(30.seconds),
    Minute1(1.minutes),

    /** Element's own grace period, and the default. */
    Minutes2(2.minutes),
    Minutes5(5.minutes),
    Minutes15(15.minutes),
    Hour1(1.hours),
    ;

    companion object {
        val DEFAULT = Minutes2

        fun fromName(name: String?): AutoLock = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
