/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import ca.gureet.stonechat.features.push.api.GatewayKind
import ca.gureet.stonechat.features.push.api.PushProblem
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.impl.R
import io.element.android.libraries.androidutils.system.openUrlInExternalApp
import timber.log.Timber
import java.util.Locale

/** M14: test tags of the setup screen and the Delivery card, seen by UI Automator and Maestro as resource IDs. */
object StonechatPushTestTag {
    const val SETUP = "stonechat-push-setup"
    const val ALLOW = "stonechat-push-allow"
    const val GET = "stonechat-push-get"
    const val OPEN = "stonechat-push-open"
    const val TEST = "stonechat-push-test"
    const val CHECK_AGAIN = "stonechat-push-checkagain"
    const val NOT_NOW = "stonechat-push-notnow"
    const val CARD = "stonechat-push-card"
    const val CARD_STATUS = "stonechat-push-status"
    const val CARD_SET_UP = "stonechat-push-setup-open"
    const val ONLY_OWN = "stonechat-push-onlyown"
    const val CHOOSE = "stonechat-push-choose"
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.stonechatPushTestTag(tag: String): Modifier = semantics {
    testTag = tag
    testTagsAsResourceId = true
}

/** ntfy's own F-Droid page (docs.ntfy.sh/subscribe/phone/ links it). Opened in the browser or the F-Droid app. */
internal const val NTFY_INSTALL_URL = "https://f-droid.org/en/packages/io.heckel.ntfy/"

internal fun Context.openNtfyInstallPage() = openUrlInExternalApp(NTFY_INSTALL_URL)

/** Starts the distributor's launcher activity. Its package is visible to Stonechat through the UnifiedPush connector's queries. */
internal fun Context.openDistributor(packageName: String) {
    val intent = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (intent == null) {
        Timber.w("No launcher activity for the distributor")
        return
    }
    try {
        startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        Timber.w(e, "Cannot open the distributor")
    }
}

@Composable
internal fun PushStatus.headline(): String = when (this) {
    is PushStatus.Active -> stringResource(R.string.stonechat_push_status_active, distributorName)
    PushStatus.NotSetUp -> stringResource(R.string.stonechat_push_status_not_set_up)
    PushStatus.Registering -> stringResource(R.string.stonechat_push_status_registering)
    is PushStatus.Problem -> reason.text()
}

@Composable
internal fun PushProblem.text(): String = stringResource(
    when (this) {
        PushProblem.NotVerified -> R.string.stonechat_push_problem_not_verified
        PushProblem.PermissionDenied -> R.string.stonechat_push_problem_permission
        PushProblem.DistributorRemoved -> R.string.stonechat_push_problem_distributor_removed
        PushProblem.HomeserverRejected -> R.string.stonechat_push_problem_homeserver
        PushProblem.GatewayUnreachable -> R.string.stonechat_push_problem_gateway_unreachable
        PushProblem.NoOwnGateway -> R.string.stonechat_push_problem_no_own_gateway
        PushProblem.Unknown -> R.string.stonechat_push_problem_unknown
        PushProblem.EarlierPusherNotRemoved -> R.string.stonechat_push_problem_earlier_pusher
    }
)

/** ntfy's public server. It has a Matrix gateway, so it is not "the public gateway", but it is not the user's own server either. */
internal const val NTFY_PUBLIC_HOST = "ntfy.sh"

internal val GatewayKind.isNtfyPublicServer: Boolean
    get() = this is GatewayKind.Own && host.equals(NTFY_PUBLIC_HOST, ignoreCase = true)

/** Audit S1: the gateway by host, without calling any server "your own". */
@Composable
internal fun GatewayKind.text(): String = when {
    isNtfyPublicServer -> stringResource(R.string.stonechat_push_gateway_ntfy_public, host)
    this is GatewayKind.Own -> stringResource(R.string.stonechat_push_gateway_own, host)
    else -> stringResource(R.string.stonechat_push_gateway_public, host)
}

/** "Arrived in 1.4 seconds", "Nothing arrived", or null when no test has run. */
@Composable
internal fun PushTestResult.text(): String? = when (this) {
    PushTestResult.Idle -> null
    PushTestResult.Running -> stringResource(R.string.stonechat_push_test_running)
    is PushTestResult.Arrived -> stringResource(R.string.stonechat_push_test_arrived, String.format(Locale.getDefault(), "%.1f", millis / 1000.0))
    PushTestResult.NothingArrived -> stringResource(R.string.stonechat_push_test_nothing)
    PushTestResult.Failed -> stringResource(R.string.stonechat_push_test_failed)
}
