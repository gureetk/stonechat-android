/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

private class FakeFlagWindow(override var isSecure: Boolean = false) : FlagWindow {
    override val key: Any = this
    var changes = 0

    override fun applySecure(secure: Boolean) {
        if (secure != isSecure) changes++
        isSecure = secure
    }
}

class SecureWindowFlagTest {
    @Test
    fun `the flag is set while a secure screen is up and cleared after it`() {
        val window = FakeFlagWindow()
        SecureWindowFlag.acquire(window)
        assertThat(window.isSecure).isTrue()
        SecureWindowFlag.release(window)
        assertThat(window.isSecure).isFalse()
    }

    @Test
    fun `a flag that was already set (Element's PIN lock) is never cleared`() {
        val window = FakeFlagWindow(isSecure = true)
        SecureWindowFlag.acquire(window)
        SecureWindowFlag.release(window)
        assertThat(window.isSecure).isTrue()
        assertThat(window.changes).isEqualTo(0)
    }

    @Test
    fun `with two secure screens, the flag stays until the last one goes`() {
        val window = FakeFlagWindow()
        SecureWindowFlag.acquire(window)
        SecureWindowFlag.acquire(window)
        SecureWindowFlag.release(window)
        assertThat(window.isSecure).isTrue()
        SecureWindowFlag.release(window)
        assertThat(window.isSecure).isFalse()
    }

    @Test
    fun `a flag cleared by something else while a screen is up is set again`() {
        val window = FakeFlagWindow()
        SecureWindowFlag.acquire(window)
        window.isSecure = false
        SecureWindowFlag.reassert(window)
        assertThat(window.isSecure).isTrue()
        SecureWindowFlag.release(window)
        assertThat(window.isSecure).isFalse()
    }

    @Test
    fun `nothing is set again when no secure screen is up`() {
        val window = FakeFlagWindow()
        SecureWindowFlag.reassert(window)
        SecureWindowFlag.release(window)
        assertThat(window.isSecure).isFalse()
        assertThat(window.changes).isEqualTo(0)
    }

    @Test
    fun `windows are counted apart`() {
        val first = FakeFlagWindow()
        val second = FakeFlagWindow()
        SecureWindowFlag.acquire(first)
        SecureWindowFlag.acquire(second)
        SecureWindowFlag.release(first)
        assertThat(first.isSecure).isFalse()
        assertThat(second.isSecure).isTrue()
        SecureWindowFlag.release(second)
    }
}
