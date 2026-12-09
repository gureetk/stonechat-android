/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.impl.client.DisplayType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LoginScreenStepTest {
    @Test
    fun `a QR step shows the QR code with the bridge's instructions`() {
        val step = aDisplayStep(data = "fake-qr").copy(instructions = LocalizedText("Scan the code"))
        assertThat(LoginProgress.Waiting(step).toScreenStep(hasSeveralFlows = false))
            .isEqualTo(LoginScreenStep.ShowQrCode("fake-qr", "Scan the code"))
    }

    @Test
    fun `code and emoji steps show the code`() {
        assertThat(LoginProgress.Waiting(aDisplayStep(data = "1234-5678", type = DisplayType.CODE)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.ShowCode("1234-5678", null))
        assertThat(LoginProgress.Waiting(aDisplayStep(data = "🐱", type = DisplayType.EMOJI)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.ShowCode("🐱", null))
    }

    @Test
    fun `data of an unknown display type is never shown`() {
        assertThat(LoginProgress.Waiting(aDisplayStep(data = "something", type = DisplayType.UNKNOWN)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Waiting(null))
        assertThat(LoginProgress.Waiting(aDisplayStep(data = null, type = DisplayType.QR)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Waiting(null))
        // `nothing` with data: the data is not shown.
        assertThat(LoginProgress.Waiting(aDisplayStep(data = "fake-secret", type = DisplayType.NOTHING)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Waiting(null))
        // Empty data is not a code.
        assertThat(LoginProgress.Waiting(aDisplayStep(data = "", type = DisplayType.CODE)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Waiting(null))
        assertThat(LoginProgress.Waiting(aDisplayStep(data = "", type = DisplayType.QR)).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Waiting(null))
    }

    @Test
    fun `idle asks to choose a flow only when there are several`() {
        assertThat(LoginProgress.Idle.toScreenStep(hasSeveralFlows = true)).isEqualTo(LoginScreenStep.ChooseFlow)
        assertThat(LoginProgress.Idle.toScreenStep(hasSeveralFlows = false)).isEqualTo(LoginScreenStep.Starting)
    }

    @Test
    fun `outcomes map to their screens`() {
        assertThat(LoginProgress.Completed.toScreenStep(false)).isEqualTo(LoginScreenStep.Connected)
        assertThat(LoginProgress.StepNotSupported("cookies").toScreenStep(false)).isEqualTo(LoginScreenStep.StepNotSupported(UnsupportedStepKind.COOKIES))
        assertThat(LoginProgress.Failed(LoginFailure.Bridge("Bridge says no")).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Failed(LoginFailureReason.BRIDGE_ERROR, "Bridge says no"))
        assertThat(LoginProgress.Failed(LoginFailure.Expired).toScreenStep(false))
            .isEqualTo(LoginScreenStep.Failed(LoginFailureReason.EXPIRED))
    }

    @Test
    fun `the QR data and the code stay out of the screen state's text form`() {
        assertThat(LoginScreenStep.ShowQrCode("fake-secret-qr", null).toString()).doesNotContain("fake-secret-qr")
        assertThat(LoginScreenStep.ShowCode("9876-5432", null).toString()).doesNotContain("9876-5432")
    }
}
