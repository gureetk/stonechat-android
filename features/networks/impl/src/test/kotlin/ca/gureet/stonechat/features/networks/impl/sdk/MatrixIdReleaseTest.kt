/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.client.toUserIdOrNull
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.metadata.withReleaseBehavior
import io.element.android.libraries.matrix.api.core.RoomId
import org.junit.Test

// Lives with the SDK tests because it needs Element's real RoomId and UserId, which check their format only in debug builds.
class MatrixIdReleaseTest {
    @Test
    fun `bad IDs from a bridge are dropped in release builds too`() {
        withReleaseBehavior {
            // In a release build RoomId itself accepts anything...
            assertThat(RoomId("not-a-room").value).isEqualTo("not-a-room")
            // ...so the bridge code checks the format itself.
            assertThat("not-a-room".toRoomIdOrNull()).isNull()
            assertThat("".toRoomIdOrNull()).isNull()
            assertThat("@user:example.org".toRoomIdOrNull()).isNull()
            assertThat("nope".toUserIdOrNull()).isNull()
            assertThat("!room:example.org".toUserIdOrNull()).isNull()
            assertThat("!room:example.org".toRoomIdOrNull()?.value).isEqualTo("!room:example.org")
            assertThat("@user:example.org".toUserIdOrNull()?.value).isEqualTo("@user:example.org")
        }
    }

    @Test
    fun `bad IDs are dropped in debug builds without throwing`() {
        assertThat("not-a-room".toRoomIdOrNull()).isNull()
        assertThat("nope".toUserIdOrNull()).isNull()
    }
}
