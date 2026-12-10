/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Records what the scope asks of the web view's data, in order. A wipe finishes only when [finishWipe] is called.
 * [undeletable] profiles behave as Chromium does with a profile this process has loaded: the delete is refused.
 */
private class FakeWebSessionStore(
    private val names: List<String> = emptyList(),
    private val undeletable: Set<String> = emptySet(),
) : WebSessionStore {
    val calls = mutableListOf<String>()
    private val pendingWipes = mutableListOf<(Boolean) -> Unit>()

    override fun profileNames(): List<String> = names.also { calls += "list" }

    override fun deleteProfile(name: String): Boolean {
        calls += "delete $name"
        return name !in undeletable
    }

    override fun createProfile(name: String) {
        calls += "create $name"
    }

    override fun wipeProfile(profileName: String?, done: (Boolean) -> Unit) {
        calls += "wipe ${profileName ?: "default"}"
        pendingWipes += done
    }

    fun finishWipe(ok: Boolean = true) {
        val waiting = pendingWipes.toList()
        pendingWipes.clear()
        waiting.forEach { it(ok) }
    }
}

class WebSessionScopeTest {
    private val fixed = WebSessionScope.PROFILE_NAME
    private val old = "${WebSessionScope.OLD_PROFILE_PREFIX}1b2c"

    @Test
    fun `without profiles, the page waits for the wipe before it loads, and close wipes again`() {
        val store = FakeWebSessionStore()
        val scope = WebSessionScope(store, useProfile = false)
        val ready = mutableListOf<String?>()
        scope.open(onReady = { ready += it })
        assertThat(store.calls).containsExactly("wipe default")
        assertThat(ready).isEmpty()
        store.finishWipe()
        assertThat(ready).containsExactly(null)
        scope.close()
        assertThat(store.calls).containsExactly("wipe default", "wipe default").inOrder()
    }

    @Test
    fun `with profiles, every sign-in uses the one profile, wiped before the page loads and again on close (Neon 2)`() {
        val store = FakeWebSessionStore(names = listOf("Default", fixed, "other-app-profile"))
        val scope = WebSessionScope(store, useProfile = true)
        val ready = mutableListOf<String?>()
        scope.open(onReady = { ready += it })
        // The fixed profile is never deleted: once loaded in this process, Chromium would refuse.
        assertThat(store.calls).containsExactly("list", "create $fixed", "wipe $fixed").inOrder()
        assertThat(ready).isEmpty()
        store.finishWipe()
        assertThat(ready).containsExactly(fixed)
        assertThat(scope.profileName).isEqualTo(fixed)
        scope.close()
        assertThat(store.calls.last()).isEqualTo("wipe $fixed")
        assertThat(scope.profileName).isNull()
        assertThat(store.calls.filter { it.startsWith("delete") }).isEmpty()
        assertThat(store.calls).doesNotContain("wipe default")
    }

    @Test
    fun `profiles earlier builds left are deleted, or wiped when Chromium refuses, and nothing else is touched`() {
        val gone = "${WebSessionScope.OLD_PROFILE_PREFIX}gone"
        val store = FakeWebSessionStore(names = listOf("Default", old, gone, "stonechat-other", fixed), undeletable = setOf(old))
        WebSessionScope(store, useProfile = true).open(onReady = {})
        assertThat(store.calls).containsExactly(
            "list",
            "delete $old",
            "wipe $old",
            "delete $gone",
            "create $fixed",
            "wipe $fixed",
        ).inOrder()
    }

    @Test
    fun `a wipe that fails before the page loads stops the page from loading`() {
        for (useProfile in listOf(true, false)) {
            val store = FakeWebSessionStore()
            val scope = WebSessionScope(store, useProfile = useProfile)
            var loaded = false
            var failed = false
            scope.open(onReady = { loaded = true }, onFailed = { failed = true })
            store.finishWipe(ok = false)
            assertThat(loaded).isFalse()
            assertThat(failed).isTrue()
            // Closing still wipes.
            scope.close()
            assertThat(store.calls.last()).startsWith("wipe")
        }
    }

    @Test
    fun `every exit path closes once, whatever closes it first`() {
        for (useProfile in listOf(true, false)) {
            val store = FakeWebSessionStore()
            val scope = WebSessionScope(store, useProfile = useProfile)
            scope.open(onReady = {})
            store.finishWipe()
            // Success, then the screen leaving, then the step's clean-up: only the first does anything.
            scope.close()
            scope.close()
            scope.close()
            assertThat(scope.isClosed).isTrue()
            assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(2)
        }
    }

    @Test
    fun `a close before the wipe has finished stops the page from loading, and still wipes`() {
        val store = FakeWebSessionStore()
        val scope = WebSessionScope(store, useProfile = false)
        var loaded = false
        var failed = false
        scope.open(onReady = { loaded = true }, onFailed = { failed = true })
        scope.close()
        store.finishWipe()
        assertThat(loaded).isFalse()
        assertThat(failed).isFalse()
        assertThat(store.calls).containsExactly("wipe default", "wipe default")
    }

    @Test
    fun `a scope never opened touches nothing on close, and cannot be opened twice`() {
        val store = FakeWebSessionStore()
        WebSessionScope(store, useProfile = false).close()
        assertThat(store.calls).isEmpty()

        val scope = WebSessionScope(store, useProfile = true)
        var readyCount = 0
        scope.open(onReady = { readyCount++ })
        scope.open(onReady = { readyCount++ })
        store.finishWipe()
        assertThat(readyCount).isEqualTo(1)
        assertThat(store.calls.count { it.startsWith("create") }).isEqualTo(1)
    }
}
