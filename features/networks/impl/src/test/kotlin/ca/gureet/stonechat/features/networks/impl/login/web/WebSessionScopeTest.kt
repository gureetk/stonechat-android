/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Records what the scope asks of the web view's data, in order. The wipe finishes only when [finishWipe] is called. */
private class FakeWebSessionStore(private val leftovers: List<String> = emptyList()) : WebSessionStore {
    val calls = mutableListOf<String>()
    private val pendingWipes = mutableListOf<() -> Unit>()

    override fun leftoverProfiles(): List<String> = leftovers.also { calls += "list" }

    override fun createProfile(name: String) {
        calls += "create $name"
    }

    override fun deleteProfile(name: String) {
        calls += "delete $name"
    }

    override fun wipeDefault(done: () -> Unit) {
        calls += "wipe"
        pendingWipes += done
    }

    fun finishWipe() {
        val waiting = pendingWipes.toList()
        pendingWipes.clear()
        waiting.forEach { it() }
    }
}

class WebSessionScopeTest {
    private val name = "${WebSessionScope.PROFILE_PREFIX}test"

    @Test
    fun `without profiles, the page waits for the wipe before it loads, and close wipes again`() {
        val store = FakeWebSessionStore()
        val scope = WebSessionScope(store, useProfile = false)
        val ready = mutableListOf<String?>()
        scope.open { ready += it }
        assertThat(store.calls).containsExactly("wipe")
        assertThat(ready).isEmpty()
        store.finishWipe()
        assertThat(ready).containsExactly(null)
        scope.close()
        assertThat(store.calls).containsExactly("wipe", "wipe").inOrder()
    }

    @Test
    fun `with profiles, leftovers of earlier sign-ins are deleted, a new profile is made and deleted on close`() {
        val store = FakeWebSessionStore(leftovers = listOf("Default", "${WebSessionScope.PROFILE_PREFIX}old", "other-app-profile"))
        val scope = WebSessionScope(store, useProfile = true, newProfileName = { name })
        val ready = mutableListOf<String?>()
        scope.open { ready += it }
        assertThat(ready).containsExactly(name)
        assertThat(scope.profileName).isEqualTo(name)
        scope.close()
        assertThat(store.calls).containsExactly("list", "delete ${WebSessionScope.PROFILE_PREFIX}old", "create $name", "delete $name").inOrder()
        assertThat(scope.profileName).isNull()
        assertThat(store.calls).doesNotContain("wipe")
    }

    @Test
    fun `every exit path closes once, whatever closes it first`() {
        for (useProfile in listOf(true, false)) {
            val store = FakeWebSessionStore()
            val scope = WebSessionScope(store, useProfile = useProfile, newProfileName = { name })
            scope.open {}
            store.finishWipe()
            // Success, then the screen leaving, then the step's clean-up: only the first does anything.
            scope.close()
            scope.close()
            scope.close()
            assertThat(scope.isClosed).isTrue()
            val closing = if (useProfile) "delete $name" else "wipe"
            assertThat(store.calls.count { it == closing }).isEqualTo(if (useProfile) 1 else 2)
        }
    }

    @Test
    fun `a close before the wipe has finished stops the page from loading, and still wipes`() {
        val store = FakeWebSessionStore()
        val scope = WebSessionScope(store, useProfile = false)
        var loaded = false
        scope.open { loaded = true }
        scope.close()
        store.finishWipe()
        assertThat(loaded).isFalse()
        assertThat(store.calls).containsExactly("wipe", "wipe")
    }

    @Test
    fun `a scope never opened touches nothing on close, and cannot be opened twice`() {
        val store = FakeWebSessionStore()
        WebSessionScope(store, useProfile = false).close()
        assertThat(store.calls).isEmpty()

        val scope = WebSessionScope(store, useProfile = true, newProfileName = { name })
        var readyCount = 0
        scope.open { readyCount++ }
        scope.open { readyCount++ }
        assertThat(readyCount).isEqualTo(1)
        assertThat(store.calls.count { it.startsWith("create") }).isEqualTo(1)
    }

    @Test
    fun `profile names are random and carry the prefix`() {
        val store = FakeWebSessionStore()
        val first = WebSessionScope(store, useProfile = true).also { it.open {} }.profileName
        val second = WebSessionScope(store, useProfile = true).also { it.open {} }.profileName
        assertThat(first).startsWith(WebSessionScope.PROFILE_PREFIX)
        assertThat(second).startsWith(WebSessionScope.PROFILE_PREFIX)
        assertThat(first).isNotEqualTo(second)
    }
}
