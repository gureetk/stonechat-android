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
     * the cookies are gone and written to disk, with false when the wipe failed. Always calls it, once: a wipe that
     * does not answer in time counts as failed (M15 audit S4). Never throws.
     */
    fun wipeProfile(profileName: String?, done: (Boolean) -> Unit)
}

/**
 * M15 audit S4: the wipes of closing sign-ins that have not finished, shared by every [WebSessionScope] of the process.
 *
 * When one web step is followed directly by another, Compose makes the new step's web view (which calls [WebSessionScope.open])
 * before it disposes the old one (which calls [WebSessionScope.close]). Both wipe the same profile, and a wipe is a chain
 * (browsing data, then cookies), so the old step's last link could run after the new step had set its initial cookies and
 * started to load. So a new step's page waits until no closing wipe is in flight ([whenIdle]). Main thread only.
 */
internal class ClosingWipes {
    private var inFlight = 0
    private val waiting = mutableListOf<() -> Unit>()

    /** A closing wipe has been asked for. */
    fun started() {
        inFlight++
    }

    /** A closing wipe has answered (done or failed). Runs the waiting actions once the last one has. */
    fun finished() {
        if (inFlight > 0) inFlight--
        if (inFlight > 0) return
        val ready = waiting.toList()
        waiting.clear()
        ready.forEach { it() }
    }

    /** Runs [action] now when no closing wipe is in flight, otherwise when the last one has answered. */
    fun whenIdle(action: () -> Unit) {
        if (inFlight == 0) action() else waiting += action
    }

    companion object {
        /** The one every sign-in of the app uses. */
        val shared = ClosingWipes()
    }
}

/**
 * M15: one sign-in's web view data, from before the page loads until the screen has gone (brief, Part 6).
 *
 * - With profiles ([useProfile], the web view's `MULTI_PROFILE`), M15 audit (Neon 2): every sign-in uses the one
 *   profile [PROFILE_NAME]. Chromium will not delete a profile this process has loaded, so after the first sign-in of a
 *   process the profile is wiped, not deleted: [open] wipes it and waits for the wipe before the page may load, and
 *   [close] wipes it again. M15 audit S5: before it makes the profile, [open] tries to delete it, which works while this
 *   process has not loaded it, so the first sign-in after each app start begins with a new profile (and with no service
 *   workers or Cache Storage that a killed run left, which the wipe cannot remove on web views before 133).
 *   [open] also deletes the randomly named profiles (`stonechat-login-…`) that earlier builds made; one that cannot be
 *   deleted is wiped instead.
 * - Without: [open] wipes the default profile and waits for the wipe (so a run the app never closed, because Android
 *   stopped it, is wiped here); [close] wipes it again. No web view API removes service workers or Cache Storage there.
 *
 * A wipe that fails before the page loads stops the page from loading ([open]'s `onFailed`). The page also waits for
 * the closing wipes of earlier steps ([ClosingWipes], M15 audit S4). [close] is called on every way out (done, stopped,
 * failed, a new step); only the first call does anything. A close before [open] is ready stops the page from ever
 * loading. Main thread only.
 */
internal class WebSessionScope(
    private val store: WebSessionStore,
    private val useProfile: Boolean,
    private val closing: ClosingWipes,
) {
    private enum class Phase { NEW, OPENING, OPEN, CLOSED }

    private var phase = Phase.NEW

    /** The profile in use, while there is one. */
    var profileName: String? = null
        private set

    val isClosed: Boolean get() = phase == Phase.CLOSED

    /**
     * Gets the data ready. [onReady] gets the profile's name (null: the default profile) once the wipe has finished and no
     * closing wipe of an earlier step is still running, or [onFailed] is called when it failed. Neither is called once
     * [close] has come.
     */
    fun open(onReady: (profileName: String?) -> Unit, onFailed: () -> Unit = {}) {
        if (phase != Phase.NEW) return
        phase = Phase.OPENING
        val name = if (useProfile) {
            store.profileNames().filter { it.startsWith(OLD_PROFILE_PREFIX) }.forEach { old ->
                if (!store.deleteProfile(old)) store.wipeProfile(old) {}
            }
            // M15 audit S5: works while this process has not loaded the profile (the first sign-in after each start);
            // later ones are refused, and the wipe below clears the profile as before.
            store.deleteProfile(PROFILE_NAME)
            store.createProfile(PROFILE_NAME)
            PROFILE_NAME
        } else {
            null
        }
        profileName = name
        store.wipeProfile(name) { ok ->
            if (phase != Phase.OPENING) return@wipeProfile
            if (ok) {
                // M15 audit S4: an earlier step's closing wipe may still be running on the same data.
                closing.whenIdle {
                    if (phase == Phase.OPENING) {
                        phase = Phase.OPEN
                        onReady(name)
                    }
                }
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
        closing.started()
        store.wipeProfile(name) { closing.finished() }
    }

    companion object {
        /** M15 audit (Neon 2): the one profile every sign-in uses when the web view has profiles. */
        const val PROFILE_NAME = "stonechat-login"

        /** Earlier builds made a profile per sign-in, named with this prefix and a random part. They are deleted. */
        const val OLD_PROFILE_PREFIX = "stonechat-login-"
    }
}
