/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * While [enabled], marks the window secure: no screenshots or screen recording, and a blank card in recent apps.
 * Used while a login secret (a QR code or a pairing code) is on screen. The flag is cleared again when [enabled]
 * turns false or the screen goes away. Does nothing in previews, which have no activity.
 *
 * Nothing else in the app sets this flag today (checked 2026-12-07). If a later milestone adds an app-wide secure
 * mode (M13), this must not clear it: switch to a counter shared with that feature.
 */
@Composable
fun SecureWindow(enabled: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, enabled) {
        if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (enabled) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
