/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package ca.gureet.stonechat.features.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.preferences.impl.account.aPreferencesAccountState
import io.element.android.features.preferences.impl.root.PreferencesRootEvent
import io.element.android.features.preferences.impl.root.PreferencesRootState
import io.element.android.features.preferences.impl.root.aPreferencesRootState
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.assertNoNodeWithText
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class StonechatSettingsRootViewTest : RobolectricTest() {
    @Test
    fun `Element's rows that Stonechat hides are not drawn, even when the state allows them`() = runAndroidComposeUiTest {
        setView(
            aPreferencesRootState(
                preferencesAccountState = aPreferencesAccountState(
                    canReportBug = true,
                    showLinkNewDevice = true,
                    canDeactivateAccount = true,
                    accountManagementUrl = "https://account.example.org",
                ),
                showAnalyticsSettings = true,
                showLabsItem = true,
                showLocationSettings = true,
                eventSink = EventsRecorder<PreferencesRootEvent>(expectEvents = false),
            ),
        )
        assertNoNodeWithText(CommonStrings.common_report_a_problem)
        assertNoNodeWithText(CommonStrings.common_link_new_device)
        assertNoNodeWithText(CommonStrings.action_delete_account)
        assertNoNodeWithText(CommonStrings.common_analytics)
        assertNoNodeWithText(CommonStrings.common_location_sharing)
        assertNoNodeWithText(CommonStrings.action_manage_account_and_devices)
    }

    @Test
    fun `developer options show only after the version taps`() = runAndroidComposeUiTest {
        val events = EventsRecorder<PreferencesRootEvent>()
        setView(aPreferencesRootState(showDeveloperSettings = false, eventSink = events))
        onNodeWithTag(StonechatSettingsTestTag.DEVELOPER).assertDoesNotExist()
        onNodeWithTag(StonechatSettingsTestTag.VERSION).performScrollTo().performClick()
        events.assertSingle(PreferencesRootEvent.OnVersionInfoClick)
    }

    @Test
    fun `developer options open once shown`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setView(
                aPreferencesRootState(showDeveloperSettings = true, eventSink = EventsRecorder<PreferencesRootEvent>(expectEvents = false)),
                onOpenDeveloperSettings = callback,
            )
            onNodeWithTag(StonechatSettingsTestTag.DEVELOPER).performScrollTo().performClick()
        }
    }

    @Test
    fun `sign out starts Element's sign-out flow`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setView(aPreferencesRootState(eventSink = EventsRecorder<PreferencesRootEvent>(expectEvents = false)), onSignOutClick = callback)
            onNodeWithTag(StonechatSettingsTestTag.SIGN_OUT).performScrollTo().performClick()
        }
    }

    @Test
    fun `privacy and security opens`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setView(aPreferencesRootState(eventSink = EventsRecorder<PreferencesRootEvent>(expectEvents = false)), onOpenPrivacy = callback)
            onNodeWithTag(StonechatSettingsTestTag.PRIVACY).performScrollTo().performClick()
        }
    }

    @Test
    fun `networks and appearance open`() = runAndroidComposeUiTest {
        ensureCalledOnce { networks ->
            ensureCalledOnce { appearance ->
                setView(
                    aPreferencesRootState(eventSink = EventsRecorder<PreferencesRootEvent>(expectEvents = false)),
                    onOpenNetworks = networks,
                    onOpenAppearance = appearance,
                )
                onNodeWithTag(StonechatSettingsTestTag.NETWORKS).performClick()
                onNodeWithTag(StonechatSettingsTestTag.APPEARANCE).performScrollTo().performClick()
            }
        }
    }
}


private fun AndroidComposeUiTest<ComponentActivity>.setView(
    state: PreferencesRootState,
    stonechatState: StonechatSettingsState = aStonechatSettingsPreview().stonechat,
    onBackClick: () -> Unit = EnsureNeverCalled(),
    onEditProfileClick: (MatrixUser) -> Unit = EnsureNeverCalledWithParam(),
    onOpenNetworks: () -> Unit = EnsureNeverCalled(),
    onOpenNotificationSettings: () -> Unit = EnsureNeverCalled(),
    onOpenAppearance: () -> Unit = EnsureNeverCalled(),
    onOpenMediaSettings: () -> Unit = EnsureNeverCalled(),
    onOpenPrivacy: () -> Unit = EnsureNeverCalled(),
    onOpenAbout: () -> Unit = EnsureNeverCalled(),
    onOpenDeveloperSettings: () -> Unit = EnsureNeverCalled(),
    onSignOutClick: () -> Unit = EnsureNeverCalled(),
) {
    setContent {
        StonechatSettingsRootView(
            state = state,
            stonechatState = stonechatState,
            onBackClick = onBackClick,
            onEditProfileClick = onEditProfileClick,
            onOpenNetworks = onOpenNetworks,
            onOpenNotificationSettings = onOpenNotificationSettings,
            onOpenAppearance = onOpenAppearance,
            onOpenMediaSettings = onOpenMediaSettings,
            onOpenPrivacy = onOpenPrivacy,
            onOpenAbout = onOpenAbout,
            onOpenDeveloperSettings = onOpenDeveloperSettings,
            onSignOutClick = onSignOutClick,
        )
    }
}
