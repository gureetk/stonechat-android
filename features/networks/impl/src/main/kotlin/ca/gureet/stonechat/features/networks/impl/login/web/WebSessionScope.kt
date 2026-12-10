/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

/**
 * M15: the web view data a sign-in can leave behind, and how to remove it (brief, decision 5 and Part 6). The Android
 * version is [AndroidWebSessionStore]; tests use a fake. Main thread only.
 */
internal interface WebSessionStore {
    /** The names of every web view profile the app has, loaded or not. */
    fun profileNames(): List<String>

    /**
     * Deletes the profile [name] and everything it holds. False when it could not: Chromium refuses to delete a profile
     * that this process has loaded (M15 audit, Neon 2), or one a web view still uses. Never throws.
     */
    fun deleteProfile(name: String): Boolean

    /** Makes the profile [name], or loads it if it exists. */
    fun createProfile(name: String)

    /**
     * Wipes what web pages stored in the profile [profileName] (null: the default profile, which every other web view of
     * the app shares): cookies, web storage, service workers, Cache Storage and the network cache, and geolocation
     * permissions; for the default profile also saved HTTP auth and form data. Calls [done] on the main thread once
     * the cookies are gone and written to disk, with false when the wipe failed. Never throws.
     */
    fun wipeProfile(profileName: String?, done: (Boolean) -> Unit)
}

/**
 * M15: one sign-in's web view data, from before the page loads until the screen has gone (brief, Part 6).
 *
 * - With profiles ([useProfile], the web view's `MULTI_PROFILE`), M15 audit (Neon 2): every sign-in uses the one
 *   profile [PROFILE_NAME]. Chromium will not delete a profile this process has loaded, so the sign-in does not try to
 *   delete its own profile: [open] wipes it and waits for the wipe before the page may load, and [close] wipes it again.
 *   [open] also deletes the randomly named profiles (`stonechat-login-…`) that earlier builds made; one that cannot be
 *   deleted is wiped instead.
 * - Without: [open] wipes the default profile and waits for the wipe (so a run the app never closed, because Android
 *   stopped it, is wiped here); [close] wipes it again.
 *
 * A wipe that fails before the page loads stops the page from loading ([open]'s `onFailed`). [close] is called on
 * every way out (done, stopped, failed, a new step); only the first call does anything. A close before [open] is ready
 * stops the page from ever loading. Main thread only.
 */
internal class WebSessionScope(
    private val store: WebSessionStore,
    private val useProfile: Boolean,
) {
    private enum class Phase { NEW, OPENING, OPEN, CLOSED }

    private var phase = Phase.NEW

    /** The profile in use, while there is one. */
    var profileName: String? = null
        private set

    val isClosed: Boolean get() = phase == Phase.CLOSED

    /**
     * Gets the data ready. [onReady] gets the profile's name (null: the default profile) once the wipe has finished, or
     * [onFailed] is called when it failed. Neither is called once [close] has come.
     */
    fun open(onReady: (profileName: String?) -> Unit, onFailed: () -> Unit = {}) {
        if (phase != Phase.NEW) return
        phase = Phase.OPENING
        val name = if (useProfile) {
            store.profileNames().filter { it.startsWith(OLD_PROFILE_PREFIX) }.forEach { old ->
                if (!store.deleteProfile(old)) store.wipeProfile(old) {}
            }
            store.createProfile(PROFILE_NAME)
            PROFILE_NAME
        } else {
            null
        }
        profileName = name
        store.wipeProfile(name) { ok ->
            if (phase != Phase.OPENING) return@wipeProfile
            if (ok) {
                phase = Phase.OPEN
                onReady(name)
            } else {
                onFailed()
            }
        }
    }

    /** Removes everything the sign-in left. Call after the web view is destroyed. */
    fun close() {
        if (phase == Phase.CLOSED) return
        val opened = phase != Phase.NEW
        phase = Phase.CLOSED
        if (!opened) return
        val name = profileName
        profileName = null
        store.wipeProfile(name) {}
    }

    companion object {
        /** M15 audit (Neon 2): the one profile every sign-in uses when the web view has profiles. */
        const val PROFILE_NAME = "stonechat-login"

        /** Earlier builds made a profile per sign-in, named with this prefix and a random part. They are deleted. */
        const val OLD_PROFILE_PREFIX = "stonechat-login-"
    }
}
