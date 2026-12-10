/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.networks.impl.R
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import ca.gureet.stonechat.libraries.stonechatui.StonechatPillButton
import ca.gureet.stonechat.libraries.stonechatui.securewindow.SecureWindow
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar

/** Test tags of the web sign-in screen, used by the smoke flows. */
object WebLoginTestTags {
    const val SCREEN = "stonechat-web-login"
    const val HOST = "stonechat-web-host"
    const val DONE = "stonechat-web-done"
    const val CLOSE = "stonechat-web-close"
    const val REFUSAL = "stonechat-web-refusal"
    const val BLOCKED = "stonechat-web-blocked"
}

/**
 * What the web sign-in screen shows, apart from the page itself: enough to draw every state in a preview.
 *
 * - [canFinish]: "Done" is enabled (every required field has a value).
 * - [blockedNotice]: the page tried to open an address the policy blocks; the page stayed where it was.
 * - [loadFailed]: the main page could not be loaded (no connection, a TLS error that was not bypassed).
 * - [hiddenTimedOut]: hidden mode gave up after its 60 seconds.
 */
internal data class WebLoginChrome(
    val host: String,
    val canFinish: Boolean = false,
    val submitting: Boolean = false,
    val restartNote: Boolean = false,
    val blockedNotice: Boolean = false,
    val loadFailed: Boolean = false,
    val hidden: Boolean = false,
    val hiddenTimedOut: Boolean = false,
)

/**
 * M15: the web sign-in screen (brief, Parts 5 to 7). The page runs in [page]'s isolated web view, which [pageArea]
 * draws; everything around it is here. The whole screen is a secret holder: the window is secure for its whole life.
 *
 * Every way out (the close button, the top bar's arrow, Back once the page has no history) asks "Stop signing in?";
 * Stop calls [onLeave], which leaves the screen and so ends the login on the bridge.
 */
@Composable
internal fun WebLoginContent(
    title: String,
    chrome: WebLoginChrome,
    onDone: () -> Unit,
    onLeave: () -> Unit,
    onTryAgain: () -> Unit,
    modifier: Modifier = Modifier,
    /** False in previews, so the dialog can be drawn open. */
    showStopDialogInitially: Boolean = false,
    /** Back inside the page: true when the page went back one page, false when it has no history. */
    onPageBack: () -> Boolean = { false },
    pageArea: @Composable (Modifier) -> Unit = { WebPagePlaceholder(it) },
) {
    SecureWindow(enabled = true, content = chrome.host)
    var showStop by remember { mutableStateOf(showStopDialogInitially) }
    val askToStop = { showStop = true }
    BackHandler {
        if (chrome.hidden || !onPageBack()) askToStop()
    }
    Scaffold(
        modifier = modifier.stonechatTestTag(WebLoginTestTags.SCREEN),
        topBar = {
            TopAppBar(
                titleStr = title,
                navigationIcon = {
                    IconButton(onClick = askToStop, modifier = Modifier.stonechatTestTag(WebLoginTestTags.CLOSE)) {
                        Icon(imageVector = CompoundIcons.Close(), contentDescription = stringResource(R.string.screen_stonechat_action_close))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize(),
        ) {
            if (chrome.hidden) {
                HiddenModeBody(chrome = chrome, onCancel = askToStop, onTryAgain = onTryAgain, pageArea = pageArea)
            } else {
                VisibleBody(chrome = chrome, onDone = onDone, pageArea = pageArea)
            }
        }
    }
    if (showStop) {
        ConfirmationDialog(
            title = stringResource(R.string.screen_stonechat_web_stop_title),
            content = stringResource(R.string.screen_stonechat_web_stop_body),
            submitText = stringResource(R.string.screen_stonechat_web_stop),
            cancelText = stringResource(R.string.screen_stonechat_web_keep_going),
            destructiveSubmit = true,
            onSubmitClick = {
                showStop = false
                onLeave()
            },
            onDismiss = { showStop = false },
        )
    }
}

@Composable
private fun ColumnScope.VisibleBody(chrome: WebLoginChrome, onDone: () -> Unit, pageArea: @Composable (Modifier) -> Unit) {
    HostBar(chrome.host)
    if (chrome.blockedNotice) {
        Notice(text = stringResource(R.string.screen_stonechat_web_blocked), modifier = Modifier.stonechatTestTag(WebLoginTestTags.BLOCKED))
    }
    if (chrome.loadFailed) {
        Notice(text = stringResource(R.string.screen_stonechat_web_load_failed))
    }
    val pageDescription = stringResource(R.string.screen_stonechat_web_page_a11y, chrome.host)
    pageArea(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .semantics { contentDescription = pageDescription }
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgCanvasDefault)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (chrome.restartNote) {
            Text(
                text = stringResource(R.string.screen_stonechat_login_restart_note),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
        Text(
            text = stringResource(R.string.screen_stonechat_web_hint),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
        )
        StonechatPillButton(
            text = stringResource(R.string.screen_stonechat_action_done),
            onClick = onDone,
            enabled = chrome.canFinish,
            showProgress = chrome.submitting,
            modifier = Modifier.stonechatTestTag(WebLoginTestTags.DONE),
        )
    }
}

@Composable
private fun ColumnScope.HiddenModeBody(
    chrome: WebLoginChrome,
    onCancel: () -> Unit,
    onTryAgain: () -> Unit,
    pageArea: @Composable (Modifier) -> Unit,
) {
    // The page runs in a 1 by 1 dp view that cannot be seen (brief, decision 11).
    pageArea(Modifier.size(1.dp))
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (chrome.hiddenTimedOut) {
            Icon(
                imageVector = CompoundIcons.ErrorSolid(),
                contentDescription = null,
                tint = ElementTheme.colors.iconCriticalPrimary,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = stringResource(R.string.screen_stonechat_web_hidden_failed_title),
                style = ElementTheme.typography.fontHeadingSmMedium,
                color = ElementTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.screen_stonechat_web_hidden_failed_body),
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Button(text = stringResource(R.string.screen_stonechat_action_try_again), onClick = onTryAgain, modifier = Modifier.fillMaxWidth())
            TextButton(text = stringResource(R.string.screen_stonechat_action_close), onClick = onCancel, modifier = Modifier.fillMaxWidth())
        } else {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.screen_stonechat_web_signing_in),
                style = ElementTheme.typography.fontBodyLgRegular,
                color = ElementTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            HostBar(chrome.host)
            Spacer(Modifier.height(8.dp))
            TextButton(text = stringResource(R.string.screen_stonechat_web_cancel), onClick = onCancel, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The lock and the host of the page shown, and nothing else from its address (brief, decision 9). */
@Composable
private fun HostBar(host: String) {
    val description = stringResource(R.string.screen_stonechat_web_secure_a11y, host)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = CompoundIcons.LockSolid(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = host,
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
            maxLines = 1,
            // M15 audit S2: a long host loses its start, never its end: the end says whose site it is.
            overflow = TextOverflow.StartEllipsis,
            modifier = Modifier.stonechatTestTag(WebLoginTestTags.HOST),
        )
    }
}

@Composable
private fun Notice(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textCriticalPrimary,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Where the page goes: drawn in previews, where a web view cannot be rendered. */
@Composable
internal fun WebPagePlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(ElementTheme.colors.bgSubtlePrimary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.screen_stonechat_web_page_placeholder),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

/** One preview state of [WebLoginContent]. */
internal data class WebLoginPreviewState(val chrome: WebLoginChrome, val stopDialog: Boolean = false)

internal class WebLoginPreviewProvider : PreviewParameterProvider<WebLoginPreviewState> {
    override val values: Sequence<WebLoginPreviewState>
        get() = sequenceOf(
            // 0: the page, "Done" disabled.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org")),
            // 1: "Done" enabled.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org", canFinish = true)),
            // 2: sending.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org", canFinish = true, submitting = true)),
            // 3: the stop dialog.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org"), stopDialog = true),
            // 4: the first page of a run that Try again started.
            WebLoginPreviewState(WebLoginChrome(host = "login.example.org", restartNote = true)),
            // 5: a blocked navigation.
            WebLoginPreviewState(WebLoginChrome(host = "login.example.org", blockedNotice = true)),
            // 6: a long international host, in its punycode form.
            WebLoginPreviewState(WebLoginChrome(host = "accounts.xn--exmple-cua.login.example.org")),
            // 7: hidden mode, signing in.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org", hidden = true)),
            // 8: hidden mode, gave up.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org", hidden = true, hiddenTimedOut = true)),
            // 9: the page could not load.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org", loadFailed = true)),
            // 10: a host too long for the bar (M15 audit S2): the start is cut, and the end, which says whose site it is, shows.
            WebLoginPreviewState(WebLoginChrome(host = "www.example.org.account-security-check.verify-your-login.attacker.example")),
        )
}

@PreviewsDayNight
@Composable
internal fun WebLoginContentPreview(@PreviewParameter(WebLoginPreviewProvider::class) state: WebLoginPreviewState) = ElementPreview {
    WebLoginContent(
        title = "Connect Example",
        chrome = state.chrome,
        onDone = {},
        onLeave = {},
        onTryAgain = {},
        showStopDialogInitially = state.stopDialog,
    )
}
