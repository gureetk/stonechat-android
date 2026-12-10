/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.networks.impl.login.LoginScreenStep

/**
 * M15a: the web sign-in screen's state, with a stand-in for the page. The collector is made per step and cleared when
 * the step ends; its values reach [onFinish] only. M15b replaces the stand-in with the isolated web view.
 */
@Composable
internal fun WebLoginScreen(
    title: String,
    step: LoginScreenStep.WebLogin,
    onFinish: (CollectedValues) -> Unit,
    onLeave: () -> Unit,
    onTryAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val page = step.page
    val collector = remember(page.key) { CookieLoginCollector(page.step) { it.isCollectable(page.features) } }
    var collected by remember(page.key) { mutableStateOf(collector.state) }
    DisposableEffect(collector) {
        onDispose {
            collector.clear()
            collected = collector.state
        }
    }
    WebLoginContent(
        title = title,
        chrome = WebLoginChrome(
            host = page.host,
            canFinish = collected.canFinishByHand,
            submitting = step.submitting,
            restartNote = step.restartNote,
        ),
        onDone = { if (collector.state.canFinishByHand) onFinish(collector.state.values) },
        onLeave = onLeave,
        onTryAgain = onTryAgain,
        modifier = modifier,
    )
}
