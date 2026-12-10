/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import ca.gureet.stonechat.features.networks.impl.login.LoginScreenStep
import kotlinx.coroutines.delay

/** Decision 8: how long the collected values must stay unchanged before an automatic submit. */
internal const val AUTO_SUBMIT_SETTLE_MS = 500L

/** After the last read before an automatic submit: time for the local-storage message to come back. */
internal const val AUTO_SUBMIT_LAST_READ_MS = 300L

/** Decision 11: how long hidden mode waits for the values before it gives up. */
internal const val HIDDEN_TIMEOUT_MS = 60_000L

/**
 * M15: the web sign-in screen. Each step (each [WebLoginPage.key]) gets its own collector and its own isolated web
 * view ([WebLoginController]), both ended when the step ends however it ends: the values are cleared, the web view
 * destroyed and its data deleted. Previews draw a placeholder instead of the web view.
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
    // A new step starts from nothing: a new web view, a new collector.
    key(step.page.key) {
        WebLoginStepScreen(title = title, step = step, onFinish = onFinish, onLeave = onLeave, onTryAgain = onTryAgain, modifier = modifier)
    }
}

@Composable
private fun WebLoginStepScreen(
    title: String,
    step: LoginScreenStep.WebLogin,
    onFinish: (CollectedValues) -> Unit,
    onLeave: () -> Unit,
    onTryAgain: () -> Unit,
    modifier: Modifier,
) {
    val page = step.page
    val inPreview = LocalInspectionMode.current
    val collector = remember { CookieLoginCollector(page.step) { it.isCollectable(page.features) } }
    val controller = remember { if (inPreview) null else WebLoginController(page, collector) }
    DisposableEffect(Unit) {
        onDispose {
            controller?.release()
            collector.clear()
        }
    }
    val collected = controller?.collected ?: collector.state
    val version = controller?.version ?: collector.version
    val submitting = step.submitting
    val latestSubmitting by rememberUpdatedState(submitting)
    val latestOnFinish by rememberUpdatedState(onFinish)

    // Decision 8: submit by itself once the values are ready and have been still for a moment, after one more read. A
    // change in between restarts the wait (the effect is keyed on the version).
    LaunchedEffect(version, collected.readyForAutoSubmit, submitting) {
        if (controller == null || submitting || !collected.readyForAutoSubmit) return@LaunchedEffect
        delay(AUTO_SUBMIT_SETTLE_MS)
        controller.collectNow()
        delay(AUTO_SUBMIT_LAST_READ_MS)
        val state = collector.state
        if (collector.version == version && state.readyForAutoSubmit && !latestSubmitting) latestOnFinish(state.values)
    }

    // Decision 11: hidden mode gives up after a minute without values.
    var hiddenTimedOut by remember { mutableStateOf(false) }
    if (page.hidden && controller != null) {
        LaunchedEffect(Unit) {
            delay(HIDDEN_TIMEOUT_MS)
            if (!latestSubmitting) hiddenTimedOut = true
        }
    }

    WebLoginContent(
        title = title,
        chrome = WebLoginChrome(
            host = controller?.host ?: page.host,
            canFinish = collected.canFinishByHand,
            submitting = submitting,
            restartNote = step.restartNote,
            blockedNotice = controller?.blockedNotice == true,
            loadFailed = controller?.loadFailed == true,
            hidden = page.hidden,
            hiddenTimedOut = hiddenTimedOut,
        ),
        onDone = {
            val state = collector.state
            if (state.canFinishByHand && !submitting) onFinish(state.values)
        },
        onLeave = onLeave,
        onTryAgain = onTryAgain,
        onPageBack = { controller?.goBack() == true },
        pageArea = { pageModifier ->
            if (controller == null) {
                WebPagePlaceholder(pageModifier)
            } else {
                AndroidView(factory = { context -> controller.view(context) }, modifier = pageModifier)
            }
        },
        modifier = modifier,
    )
}
