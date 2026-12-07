/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.ui

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import java.util.WeakHashMap

/**
 * While [enabled], marks the window secure: no screenshots or screen recording, and a blank card in recent apps.
 * Used while a login secret (a QR code or a pairing code) may be on screen. Does nothing in previews, which have no activity.
 *
 * Element also sets this flag: `LockScreenService.handleSecureFlag` (from `MainActivity`) sets it on Android 12 and
 * older while a PIN is set up. So the flag is counted per window ([SecureWindowFlag]), and it is cleared only by the
 * last secure screen to go away, and only when it was not already set before the first one came.
 *
 * Element's handler also clears the flag when no PIN is set, as the activity starts, and that can land after this
 * screen came up (a screen restored after the app was stopped, slow preferences at start). So while [enabled], the
 * flag is checked again at once whenever [content] changes (pass what is shown: each new QR code or code), and every
 * [REASSERT_INTERVAL_MS] while the same code stays on screen. A check is one read of the window's flags.
 */
@Composable
fun SecureWindow(enabled: Boolean, content: Any? = null) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, enabled) {
        if (enabled) SecureWindowFlag.acquire(window.asFlagWindow())
        onDispose {
            if (enabled) SecureWindowFlag.release(window.asFlagWindow())
        }
    }
    // Keyed on [content], so it runs again for each new code. (An effect, not a SideEffect: Compose may skip this
    // function when only [content] changes, because the body reads nothing else of it.)
    LaunchedEffect(window, enabled, content) {
        if (!enabled) return@LaunchedEffect
        val flagWindow = window.asFlagWindow()
        while (true) {
            SecureWindowFlag.reassert(flagWindow)
            delay(REASSERT_INTERVAL_MS)
        }
    }
}

/** How often a secure screen checks that nothing else cleared the flag. */
internal const val REASSERT_INTERVAL_MS = 500L

/** What [SecureWindowFlag] needs from a [Window], so that the counting can be unit-tested without Android. */
internal interface FlagWindow {
    val key: Any
    val isSecure: Boolean
    fun applySecure(secure: Boolean)
}

private fun Window.asFlagWindow(): FlagWindow = object : FlagWindow {
    override val key: Any = this@asFlagWindow
    override val isSecure: Boolean get() = (attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
    override fun applySecure(secure: Boolean) {
        if (secure) addFlags(WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

/** Counts the secure screens of each window. Main thread only, like the composition that calls it. */
internal object SecureWindowFlag {
    private class Holders(val wasSecureBefore: Boolean) {
        var count = 0
    }

    private val holders = WeakHashMap<Any, Holders>()

    fun acquire(window: FlagWindow) {
        val entry = holders.getOrPut(window.key) { Holders(wasSecureBefore = window.isSecure) }
        entry.count++
        // Set again for every screen, in case something else cleared it in between.
        window.applySecure(true)
    }

    /** Sets the flag again if it was cleared by something else while a secure screen is up. */
    fun reassert(window: FlagWindow) {
        if (holders[window.key] != null && !window.isSecure) window.applySecure(true)
    }

    fun release(window: FlagWindow) {
        val entry = holders[window.key] ?: return
        entry.count--
        if (entry.count > 0) return
        holders.remove(window.key)
        if (!entry.wasSecureBefore) window.applySecure(false)
    }
}
