/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import ca.gureet.stonechat.pushproviders.unifiedpush.EarlierPusherNotRemovedException
import ca.gureet.stonechat.pushproviders.unifiedpush.NoOwnGatewayException
import ca.gureet.stonechat.pushproviders.unifiedpush.OwnGatewayUnreachableException
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.push.api.PusherRegistrationFailure
import org.junit.Test

class FailureKindTest {
    @Test
    fun `Element's failures and Stonechat's refusals map to their kinds`() {
        assertThat(PusherRegistrationFailure.NoDistributorsAvailable().toFailureKind()).isEqualTo(RegistrationFailureKind.NoDistributors)
        assertThat(PusherRegistrationFailure.NoProvidersAvailable().toFailureKind()).isEqualTo(RegistrationFailureKind.NoDistributors)
        assertThat(PusherRegistrationFailure.AccountNotVerified().toFailureKind()).isEqualTo(RegistrationFailureKind.NotVerified)
        assertThat(NoOwnGatewayException().toFailureKind()).isEqualTo(RegistrationFailureKind.NoOwnGateway)
        assertThat(OwnGatewayUnreachableException().toFailureKind()).isEqualTo(RegistrationFailureKind.GatewayUnreachable)
        assertThat(EarlierPusherNotRemovedException().toFailureKind()).isEqualTo(RegistrationFailureKind.EarlierPusherNotRemoved)
        assertThat(DistributorChoiceNeededException().toFailureKind()).isEqualTo(RegistrationFailureKind.DistributorChoiceNeeded)
        assertThat(IllegalStateException("Registration failed").toFailureKind()).isEqualTo(RegistrationFailureKind.Unknown)
    }
}
