/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

import ca.gureet.stonechat.features.networks.impl.http.HttpAnswer
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The wire types that can hold login secrets or account names keep them out of their text form. */
class ProvisioningDtosTextTest {
    @Test
    fun `display and wait leaves out the QR data and the image address`() {
        val text = DisplayAndWaitDto(type = "qr", data = "fake-secret-qr", imageUrl = "mxc://example.org/fake-secret").toString()
        assertThat(text).doesNotContain("fake-secret")
        assertThat(text).contains("qr")
    }

    @Test
    fun `logins, profiles and completed steps leave out IDs, names and numbers`() {
        val login = WhoamiLoginDto(
            id = "+10000000000",
            name = "fake-secret-name",
            profile = RemoteProfileDto(phone = "+10000000000", name = "fake-secret-name", email = "user@example.org"),
        )
        for (text in listOf(login.toString(), login.profile.toString(), CompleteDto(userLoginId = "+10000000000").toString())) {
            assertThat(text).doesNotContain("+10000000000")
            assertThat(text).doesNotContain("fake-secret")
            assertThat(text).doesNotContain("user@example.org")
        }
    }

    @Test
    fun `an HTTP answer leaves out its body`() {
        val text = HttpAnswer(200, """{"display_and_wait":{"data":"fake-secret-qr"}}""").toString()
        assertThat(text).doesNotContain("fake-secret")
        assertThat(text).contains("200")
    }
}
