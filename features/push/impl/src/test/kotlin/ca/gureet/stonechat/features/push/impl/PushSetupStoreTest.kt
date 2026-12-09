/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PushSetupStoreTest {
    private val alice = SessionId("@alice:example.org")
    private val bob = SessionId("@bob:example.org")

    @Test
    fun `both choices are off by default and kept per account`() = runTest {
        val store = PushSetupStore(FakePreferenceDataStoreFactory())
        assertThat(store.notNow(alice).first()).isFalse()
        assertThat(store.onlyOwnGateway(alice).first()).isFalse()
        store.setNotNow(alice, true)
        store.setOnlyOwnGateway(bob, true)
        assertThat(store.notNow(alice).first()).isTrue()
        assertThat(store.notNow(bob).first()).isFalse()
        assertThat(store.onlyOwnGateway(alice).first()).isFalse()
        assertThat(store.onlyOwnGateway(bob).first()).isTrue()
    }
}
