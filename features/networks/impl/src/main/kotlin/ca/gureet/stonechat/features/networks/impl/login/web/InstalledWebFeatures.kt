/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import androidx.webkit.WebViewFeature
import timber.log.Timber

/**
 * M15: asks the installed web view what it supports (brief, decision 6). Never assumed: an old web view, or none, gives
 * [WebFeatures.NONE], and the screen then refuses what needs the missing features. The result is logged (features
 * only), so the emulator's answer shows in the smoke job's log.
 */
internal fun readInstalledWebFeatures(): WebFeatures {
    val features = try {
        WebFeatures(
            webMessageListener = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER),
            documentStartScript = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT),
            multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE),
        )
    } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
        // No web view package, or one that fails to load.
        Timber.tag("StonechatWebLogin").w("web view features unavailable: ${e.javaClass.simpleName}")
        WebFeatures.NONE
    }
    Timber.tag("StonechatWebLogin").d("web view features: $features")
    return features
}
