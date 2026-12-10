/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import java.util.UUID

/**
 * M15: the web view data a sign-in can leave behind, and how to remove it (brief, decision 5 and Part 6). The Android
 * version is [AndroidWebSessionStore]; tests use a fake.
 */
internal interface WebSessionStore {
    /** Profiles an earlier sign-in made and could not delete (the app was stopped, or the profile was still in use). */
    fun leftoverProfiles(): List<String>

    /** Makes the throwaway profile [name]. */
    fun createProfile(name: String)

    /** Wipes the profile's cookies and storage and deletes it with everything else it holds. Never throws. */
    fun deleteProfile(name: String)

    /**
     * Wipes the default profile, which every other web view of the app shares: cookies, web storage, saved HTTP auth
     * and form data. Calls [done] on the main thread once the cookies are gone.
     */
    fun wipeDefault(done: () -> Unit)
}

/**
 * M15: one sign-in's web view data, from before the page loads until the screen has gone (brief, Part 6).
 *
 * - With a profile ([useProfile], the web view's `MULTI_PROFILE`): [open] deletes the profiles earlier sign-ins left,
 *   makes a new one with a random name and hands its name to the web view; [close] deletes it.
 * - Without: [open] wipes the default profile and waits for the cookies to be gone before the page may load (so a run
 *   the app never closed, because Android stopped it, is wiped here); [close] wipes it again.
 *
 * [close] is called on every way out (done, stopped, failed, a new step); only the first call does anything. A close
 * before [open] is ready stops the page from ever loading. Main thread only.
 */
internal class WebSessionScope(
    private val store: WebSessionStore,
    private val useProfile: Boolean,
    private val newProfileName: () -> String = { PROFILE_PREFIX + UUID.randomUUID() },
) {
    private enum class Phase { NEW, OPENING, OPEN, CLOSED }

    private var phase = Phase.NEW

    /** The throwaway profile, while there is one. */
    var profileName: String? = null
        private set

    val isClosed: Boolean get() = phase == Phase.CLOSED

    /** Gets the data ready; [onReady] gets the profile's name (null: the default profile) unless [close] came first. */
    fun open(onReady: (profileName: String?) -> Unit) {
        if (phase != Phase.NEW) return
        phase = Phase.OPENING
        if (useProfile) {
            store.leftoverProfiles().filter { it.startsWith(PROFILE_PREFIX) }.forEach(store::deleteProfile)
            val name = newProfileName()
            store.createProfile(name)
            profileName = name
            phase = Phase.OPEN
            onReady(name)
        } else {
            store.wipeDefault {
                if (phase == Phase.OPENING) {
                    phase = Phase.OPEN
                    onReady(null)
                }
            }
        }
    }

    /** Removes everything the sign-in left. Call after the web view is destroyed: a profile in use cannot be deleted. */
    fun close() {
        if (phase == Phase.CLOSED) return
        val opened = phase != Phase.NEW
        phase = Phase.CLOSED
        if (!opened) return
        val name = profileName
        profileName = null
        if (useProfile) {
            if (name != null) store.deleteProfile(name)
        } else {
            store.wipeDefault {}
        }
    }

    companion object {
        /** Every throwaway profile's name starts with this, so leftovers can be found and nothing else is touched. */
        const val PROFILE_PREFIX = "stonechat-login-"
    }
}
